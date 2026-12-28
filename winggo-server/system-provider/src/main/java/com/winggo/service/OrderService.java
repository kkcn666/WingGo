package com.winggo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.NumUtil;
import com.winggo.common.OrderRules;
import com.winggo.common.PageResult;
import com.winggo.common.PageUtils;
import com.winggo.common.TimeUtil;
import com.winggo.common.UserContext;
import com.winggo.common.UserPrincipal;
import com.winggo.common.enums.AuditStatus;
import com.winggo.common.enums.DishStatus;
import com.winggo.common.enums.DroneStatus;
import com.winggo.common.enums.OrderStatus;
import com.winggo.common.enums.OrderStatusGroup;
import com.winggo.common.enums.TaskStatus;
import com.winggo.dto.OrderDtos;
import com.winggo.entity.ConsumerAddress;
import com.winggo.entity.DeliveryTask;
import com.winggo.entity.Dish;
import com.winggo.entity.Drone;
import com.winggo.entity.DroneNest;
import com.winggo.entity.Merchant;
import com.winggo.entity.OrderEntity;
import com.winggo.entity.OrderItem;
import com.winggo.entity.Review;
import com.winggo.entity.StatusTransitionLog;
import com.winggo.entity.SysUser;
import com.winggo.entity.TracePoint;
import com.winggo.mapper.ConsumerAddressMapper;
import com.winggo.mapper.DeliveryTaskMapper;
import com.winggo.mapper.DishMapper;
import com.winggo.mapper.DroneMapper;
import com.winggo.mapper.DroneNestMapper;
import com.winggo.mapper.MerchantMapper;
import com.winggo.mapper.OrderItemMapper;
import com.winggo.mapper.OrderMapper;
import com.winggo.mapper.ReviewMapper;
import com.winggo.mapper.StatusTransitionLogMapper;
import com.winggo.mapper.SysUserMapper;
import com.winggo.mapper.TracePointMapper;
import com.winggo.vo.OrderActionsVO;
import com.winggo.vo.OrderDetailVO;
import com.winggo.vo.OrderDroneVO;
import com.winggo.vo.OrderItemVO;
import com.winggo.vo.OrderSummaryVO;
import com.winggo.vo.OrderTaskVO;
import com.winggo.vo.ReviewVO;
import com.winggo.vo.TimelineItemVO;
import com.winggo.vo.TrackingVO;

import lombok.RequiredArgsConstructor;

/**
 * 订单服务：下单（服务端重算/快照/幂等）、订单与追踪查询、列表与统计、可用操作计算。
 *
 * <p>本类不直接做状态迁移（由 {@link DeliveryFlowService} 集中处理）；查询中的
 * {@code availableActions} 每次都按当前登录人实时计算，不缓存角色化动作。</p>
 */
@Service
@RequiredArgsConstructor
public class OrderService {

    /** 同一 JVM 内串行化下单（保证订单号序列与 requestId 幂等判断在提交后可见）。 */
    private static final Object ORDER_CREATE_LOCK = new Object();

    private static final DateTimeFormatter ORDER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final FlightPlan flightPlan;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final DeliveryTaskMapper taskMapper;
    private final TracePointMapper tracePointMapper;
    private final ReviewMapper reviewMapper;
    private final MerchantMapper merchantMapper;
    private final SysUserMapper sysUserMapper;
    private final DroneMapper droneMapper;
    private final DroneNestMapper nestMapper;
    private final DishMapper dishMapper;
    private final ConsumerAddressMapper addressMapper;
    private final StatusTransitionLogMapper logMapper;
    private final CacheService cacheService;
    private final ReviewService reviewService;
    private final PlatformTransactionManager transactionManager;

    // ==================== 下单（E-01） ====================

    /**
     * 创建订单：校验明细/地址/菜品可售，服务端按数据库价格重算金额并保存快照；
     * 模拟支付成功，初始 WAIT_ACCEPT；同一消费者相同 requestId 幂等返回原订单。
     *
     * @param request 下单请求
     * @return 订单详情
     */
    public OrderDetailVO createOrder(OrderDtos.OrderCreateRequest request) {
        UserPrincipal principal = UserContext.requireUser();
        if (!principal.isCustomer()) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN, "仅消费者可下单");
        }
        String requestId = trimToNull(request.getRequestId());
        if (requestId != null && requestId.length() > 64) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "requestId 最多 64 个字符");
        }
        String remark = request.getRemark() == null ? null : request.getRemark().trim();
        if (remark != null && remark.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "备注最多 200 个字符");
        }

        // 幂等快路径：同一消费者 + 相同 requestId 直接返回已创建订单
        if (requestId != null) {
            OrderEntity existing = findByIdempotencyKey(principal.getUserId(), requestId);
            if (existing != null) {
                return getOrderDetail(existing.getId());
            }
        }

        synchronized (ORDER_CREATE_LOCK) {
            OrderEntity existing = requestId == null ? null : findByIdempotencyKey(principal.getUserId(), requestId);
            if (existing != null) {
                return getOrderDetail(existing.getId());
            }
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            OrderEntity created = tx.execute(status -> doCreateOrder(principal, request, requestId, remark));
            if (created == null) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "订单创建失败");
            }
            return getOrderDetail(created.getId());
        }
    }

    /**
     * 真正落库的下单事务体。
     *
     * @param principal 当前消费者
     * @param request   下单请求
     * @param requestId 清洗后的幂等请求号
     * @param remark    清洗后的备注
     * @return 已插入的订单实体
     */
    private OrderEntity doCreateOrder(UserPrincipal principal, OrderDtos.OrderCreateRequest request,
                                      String requestId, String remark) {
        LocalDateTime now = TimeUtil.now();

        // 1. 校验明细：空明细 50002；数量 1–99（50011）；同一菜品合并数量
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessException(ErrorCode.ORDER_ITEMS_EMPTY);
        }
        Map<Long, Integer> merged = new LinkedHashMap<>();
        for (OrderDtos.OrderItemRequest item : request.getItems()) {
            if (item == null) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "订单明细项不能为空");
            }
            Integer quantity = item.getQuantity();
            if (quantity == null || quantity < 1 || quantity > 99) {
                throw new BusinessException(ErrorCode.QUANTITY_INVALID);
            }
            if (item.getDishId() == null) {
                throw new BusinessException(ErrorCode.DISH_NOT_SELLABLE, "菜品 id 不能为空");
            }
            int sum = merged.getOrDefault(item.getDishId(), 0) + quantity;
            if (sum > 99) {
                throw new BusinessException(ErrorCode.QUANTITY_INVALID, "同一菜品数量合计须为 1–99");
            }
            merged.put(item.getDishId(), sum);
        }

        // 2. 地址必须存在且属于当前消费者
        if (request.getAddressId() == null) {
            throw new BusinessException(ErrorCode.ADDRESS_INVALID);
        }
        ConsumerAddress address = addressMapper.selectById(request.getAddressId());
        if (address == null || !address.getUserId().equals(principal.getUserId())) {
            throw new BusinessException(ErrorCode.ADDRESS_INVALID);
        }

        // 3. 菜品必须存在、未删除、APPROVED + ON_SALE，所属商家 APPROVED
        List<Dish> dishes = dishMapper.selectBatchIds(merged.keySet());
        Map<Long, Dish> dishMap = new HashMap<>();
        for (Dish dish : dishes) {
            dishMap.put(dish.getId(), dish);
        }
        Set<Long> merchantIds = new HashSet<>();
        for (Long dishId : merged.keySet()) {
            Dish dish = dishMap.get(dishId);
            if (dish == null || dish.getDeleted() == null || dish.getDeleted() != 0
                    || !AuditStatus.APPROVED.name().equals(dish.getAuditStatus())
                    || !DishStatus.ON_SALE.name().equals(dish.getStatus())) {
                throw new BusinessException(ErrorCode.DISH_NOT_SELLABLE,
                        "菜品不可售（不存在、未通过审核或已下架）：dishId=" + dishId);
            }
            merchantIds.add(dish.getMerchantId());
        }
        if (merchantIds.size() > 1) {
            throw new BusinessException(ErrorCode.CROSS_MERCHANT_ORDER);
        }
        Long merchantId = merchantIds.iterator().next();
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null || !AuditStatus.APPROVED.name().equals(merchant.getStatus())) {
            throw new BusinessException(ErrorCode.DISH_NOT_SELLABLE, "商家未通过审核，菜品不可售");
        }
        for (Dish dish : dishMap.values()) {
            if (!dish.getMerchantId().equals(merchantId)) {
                throw new BusinessException(ErrorCode.DISH_NOT_SELLABLE);
            }
        }

        // 4. 服务端重算金额与重量（忽略前端传入的任何金额）
        BigDecimal productAmount = BigDecimal.ZERO;
        int totalWeight = 0;
        for (Map.Entry<Long, Integer> entry : merged.entrySet()) {
            Dish dish = dishMap.get(entry.getKey());
            int qty = entry.getValue();
            productAmount = productAmount.add(dish.getPrice().multiply(BigDecimal.valueOf(qty)));
            totalWeight += dish.getWeightGrams() * qty;
        }
        productAmount = productAmount.setScale(2, RoundingMode.HALF_UP);
        BigDecimal deliveryFee = new BigDecimal("0.00");
        BigDecimal totalAmount = productAmount.add(deliveryFee).setScale(2, RoundingMode.HALF_UP);

        // 5. 写订单快照
        OrderEntity order = new OrderEntity();
        order.setOrderNo(nextOrderNo(now.format(ORDER_DATE)));
        order.setCustomerId(principal.getUserId());
        order.setMerchantId(merchantId);
        order.setRequestId(requestId);
        order.setReceiverName(address.getReceiverName());
        order.setReceiverPhone(address.getPhone());
        order.setReceiverAddress(address.getAddressDetail());
        order.setReceiverX(NumUtil.round(address.getX(), 2));
        order.setReceiverY(NumUtil.round(address.getY(), 2));
        order.setPickupName(merchant.getShopName());
        order.setPickupAddress(merchant.getAddressDetail());
        order.setPickupX(NumUtil.round(merchant.getPickupX(), 2));
        order.setPickupY(NumUtil.round(merchant.getPickupY(), 2));
        order.setProductAmount(productAmount);
        order.setDeliveryFee(deliveryFee);
        order.setTotalAmount(totalAmount);
        order.setTotalWeightGrams(totalWeight);
        order.setRemark(remark == null || remark.isEmpty() ? null : remark);
        order.setStatus(OrderStatus.WAIT_ACCEPT.name());
        order.setPayStatus("SIMULATED_PAID");
        order.setPaymentNo("PAY-" + now.format(STAMP) + "-" + random4());
        order.setPaidAt(now);
        order.setExceptionRecoverable(0);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        orderMapper.insert(order);

        // 6. 写明细快照 + 累计菜品销量
        for (Map.Entry<Long, Integer> entry : merged.entrySet()) {
            Dish dish = dishMap.get(entry.getKey());
            int qty = entry.getValue();
            OrderItem item = new OrderItem();
            item.setOrderId(order.getId());
            item.setDishId(dish.getId());
            item.setDishName(dish.getName());
            item.setDishImage(dish.getImageUrl());
            item.setUnitPrice(dish.getPrice().setScale(2, RoundingMode.HALF_UP));
            item.setQuantity(qty);
            item.setWeightGrams(dish.getWeightGrams());
            item.setSubtotal(dish.getPrice().multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP));
            item.setCreatedAt(now);
            orderItemMapper.insert(item);
            dishMapper.update(null, new LambdaUpdateWrapper<Dish>()
                    .eq(Dish::getId, dish.getId())
                    .setSql("sales_count = sales_count + " + qty));
        }

        // 7. 状态日志
        insertLog("ORDER", order.getId(), order.getId(), null, OrderStatus.WAIT_ACCEPT.name(),
                "ORDER_CREATED", principal.getUserId(), "CUSTOMER", "创建订单并完成模拟支付", now);

        cacheService.evictDashboard();
        return order;
    }

    /**
     * 按（消费者 id, requestId）查已创建订单。
     *
     * @param customerId 消费者 id
     * @param requestId  幂等请求号
     * @return 订单实体或 null
     */
    private OrderEntity findByIdempotencyKey(Long customerId, String requestId) {
        return orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>()
                .eq(OrderEntity::getCustomerId, customerId)
                .eq(OrderEntity::getRequestId, requestId)
                .last("LIMIT 1"));
    }

    /**
     * 生成当日下一个订单号：WG + yyyyMMdd + 4 位序列（从 0001 起，跳过已用号）。
     *
     * @param datePart yyyyMMdd
     * @return 唯一订单号
     */
    private String nextOrderNo(String datePart) {
        String prefix = "WG" + datePart;
        OrderEntity last = orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>()
                .likeRight(OrderEntity::getOrderNo, prefix)
                .orderByDesc(OrderEntity::getOrderNo)
                .last("LIMIT 1"));
        int next = 1;
        if (last != null && last.getOrderNo() != null && last.getOrderNo().length() == prefix.length() + 4) {
            try {
                next = Integer.parseInt(last.getOrderNo().substring(prefix.length())) + 1;
            } catch (NumberFormatException ignored) {
                next = 1;
            }
        }
        for (int i = 0; i < 9999; i++) {
            int seq = ((next - 1 + i) % 9999) + 1;
            String candidate = prefix + String.format("%04d", seq);
            if (orderMapper.selectCount(new LambdaQueryWrapper<OrderEntity>().eq(OrderEntity::getOrderNo, candidate)) == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ErrorCode.DATA_CONFLICT, "当日订单号已用尽，请稍后重试");
    }

    // ==================== 查询：详情 / 追踪 ====================

    /**
     * 订单详情（E-03）：按归属鉴权后优先读缓存；availableActions 每次按当前登录人重算。
     *
     * @param id 订单 id
     * @return 订单详情
     */
    public OrderDetailVO getOrderDetail(Long id) {
        UserPrincipal principal = UserContext.requireUser();
        OrderEntity order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        assertCanView(order, principal);
        String key = CacheService.KEY_ORDER_DETAIL + id;
        OrderDetailVO cached = cacheService.get(key, OrderDetailVO.class);
        if (cached != null) {
            cached.setAvailableActions(computeActions(cached, principal));
            return reviewForViewer(cached, principal);
        }
        OrderContext ctx = loadContext(List.of(order));
        OrderDetailVO vo = buildDetail(order, ctx, principal);
        cacheService.set(key, vo, cacheService.orderDetailTtlSeconds());
        return reviewForViewer(vo, principal);
    }

    private OrderDetailVO reviewForViewer(OrderDetailVO detail, UserPrincipal user) {
        // Merchant reviews are anonymous and must not be joinable via order details.
        if (user.isMerchant()) detail.setReview(null);
        return detail;
    }

    /**
     * 订单追踪（E-04）：读库组装完整路线/已走轨迹/当前位置/进度/模拟预计时间/合法推进事件。
     *
     * @param id 订单 id
     * @return 追踪 VO
     */
    public TrackingVO getTracking(Long id) {
        UserPrincipal principal = UserContext.requireUser();
        OrderEntity order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        assertCanView(order, principal);
        OrderContext ctx = loadContext(List.of(order));
        DeliveryTask task = ctx.latestTaskByOrder.get(id);
        TrackingVO vo = new TrackingVO();
        vo.setOrderId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setOrderStatus(order.getStatus());
        vo.setOrderStatusLabel(OrderStatus.labelOf(order.getStatus()));
        vo.setTimeline(buildTimeline(id));

        String phase;
        if (task == null) {
            phase = order.getStatus();
        } else if (OrderRules.isActiveTask(task.getStatus())) {
            phase = task.getStatus();
        } else if (OrderStatus.READY.name().equals(order.getStatus())
                || OrderStatus.WAIT_ACCEPT.name().equals(order.getStatus())
                || OrderStatus.ACCEPTED.name().equals(order.getStatus())) {
            // 异常恢复为待派单/重新待派：旧任务已是历史，阶段跟随订单状态
            phase = order.getStatus();
        } else {
            phase = task.getStatus();
        }
        vo.setPhase(phase);
        vo.setPhaseLabel(task != null && phase.equals(task.getStatus())
                ? TaskStatus.labelOf(phase) : OrderStatus.labelOf(phase));

        if (task != null) {
            Drone drone = ctx.droneById.get(task.getDroneId());
            DroneNest taskNest = ctx.nestById.get(task.getNestId());
            if (drone != null) {
                TrackingVO.TrackingDrone td = new TrackingVO.TrackingDrone();
                td.setId(drone.getId());
                td.setCode(drone.getCode());
                td.setModel(drone.getModel());
                td.setStatus(drone.getStatus());
                td.setStatusLabel(DroneStatus.labelOf(drone.getStatus()));
                td.setBatteryPercent(NumUtil.round(drone.getBatteryPercent(), 2));
                td.setNestId(drone.getNestId());
                DroneNest droneNest = ctx.nestById.get(drone.getNestId());
                td.setNestName(droneNest == null ? null : droneNest.getName());
                td.setCurrentLoadGrams(drone.getCurrentLoadGrams());
                td.setMaxPayloadGrams(drone.getMaxPayloadGrams());
                td.setCurrentTaskId(drone.getCurrentTaskId());
                if (drone.getCurrentTaskId() != null) {
                    if (drone.getCurrentTaskId().equals(task.getId())) {
                        td.setCurrentOrderNo(order.getOrderNo());
                    } else {
                        DeliveryTask cur = taskMapper.selectById(drone.getCurrentTaskId());
                        if (cur != null) {
                            OrderEntity co = orderMapper.selectById(cur.getOrderId());
                            if (co != null) {
                                td.setCurrentOrderNo(co.getOrderNo());
                            }
                        }
                    }
                }
                vo.setDrone(td);
            }
            TrackingVO.TrackingTask tt = new TrackingVO.TrackingTask();
            tt.setId(task.getId());
            tt.setTaskNo(task.getTaskNo());
            tt.setStatus(task.getStatus());
            tt.setStatusLabel(TaskStatus.labelOf(task.getStatus()));
            tt.setDroneId(task.getDroneId());
            tt.setDroneCode(drone == null ? null : drone.getCode());
            tt.setNestId(task.getNestId());
            tt.setNestName(taskNest == null ? null : taskNest.getName());
            tt.setCreatedAt(task.getCreatedAt());
            tt.setStartedAt(task.getStartedAt());
            tt.setDeliveredAt(task.getDeliveredAt());
            tt.setReturnedAt(task.getReturnedAt());
            tt.setCompletedAt(task.getCompletedAt());
            vo.setTask(tt);

            List<TrackingVO.RoutePoint> route = new ArrayList<>();
            if (taskNest != null) {
                route = RouteBuilder.buildRoute(taskNest.getX(), taskNest.getY(),
                        order.getPickupX(), order.getPickupY(), order.getReceiverX(), order.getReceiverY());
            }
            vo.setRoute(route);

            // 已走轨迹：按 seq 升序，连续重复坐标去重，重新编号 1..n
            List<TracePoint> points = tracePointMapper.selectList(new LambdaQueryWrapper<TracePoint>()
                    .eq(TracePoint::getTaskId, task.getId())
                    .orderByAsc(TracePoint::getSeq)
                    .orderByAsc(TracePoint::getId));
            List<TrackingVO.TraveledPoint> traveled = new ArrayList<>();
            TracePoint prev = null;
            int seq = 0;
            for (TracePoint point : points) {
                if (prev != null && point.getX().compareTo(prev.getX()) == 0
                        && point.getY().compareTo(prev.getY()) == 0) {
                    continue;
                }
                TrackingVO.TraveledPoint tp = new TrackingVO.TraveledPoint();
                tp.setSeq(++seq);
                tp.setX(NumUtil.round(point.getX(), 2));
                tp.setY(NumUtil.round(point.getY(), 2));
                tp.setKind(point.getPointType());
                tp.setRecordedAt(point.getRecordedAt());
                traveled.add(tp);
                prev = point;
            }
            vo.setTraveled(traveled);
            if (!traveled.isEmpty()) {
                TrackingVO.Position pos = new TrackingVO.Position();
                pos.setX(traveled.get(traveled.size() - 1).getX());
                pos.setY(traveled.get(traveled.size() - 1).getY());
                vo.setCurrentPosition(pos);
            }
            vo.setProgressPercent(route.isEmpty() ? 0
                    : (int) Math.round(traveled.size() * 100.0 / route.size()));

            if (taskNest != null) flightPlan.estimate(vo, task, order, taskNest, TimeUtil.now());
            vo.setAllowedEvents(OrderRules.allowedEvents(task.getStatus()));
        } else {
            vo.setProgressPercent(0);
            vo.setAllowedEvents(new ArrayList<>());
        }
        return vo;
    }

    // ==================== 列表与统计 ====================

    /**
     * 消费者本人订单分页（E-02）。
     *
     * @param page        页码
     * @param size        每页条数
     * @param status      精确状态（优先）
     * @param statusGroup 状态分组
     * @return 分页订单摘要
     */
    public PageResult<OrderSummaryVO> listCustomerOrders(Integer page, Integer size, String status, String statusGroup) {
        UserPrincipal principal = UserContext.requireUser();
        if (!principal.isCustomer()) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
        }
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        LambdaQueryWrapper<OrderEntity> wrapper = new LambdaQueryWrapper<OrderEntity>()
                .eq(OrderEntity::getCustomerId, principal.getUserId());
        applyStatusFilter(wrapper, status, statusGroup, false);
        return pageOrders(p, wrapper);
    }

    /**
     * 商家本店订单分页（F-01）。
     *
     * @param page        页码
     * @param size        每页条数
     * @param status      精确状态（优先）
     * @param statusGroup 状态分组
     * @param keyword     订单号关键字
     * @return 分页订单摘要
     */
    public PageResult<OrderSummaryVO> listMerchantOrders(Integer page, Integer size, String status,
                                                         String statusGroup, String keyword) {
        UserPrincipal principal = UserContext.requireUser();
        Long merchantId = requireApprovedMerchantId(principal);
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        LambdaQueryWrapper<OrderEntity> wrapper = new LambdaQueryWrapper<OrderEntity>()
                .eq(OrderEntity::getMerchantId, merchantId);
        applyStatusFilter(wrapper, status, statusGroup, false);
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(OrderEntity::getOrderNo, keyword.trim());
        }
        return pageOrders(p, wrapper);
    }

    /**
     * 商家本店订单状态统计（F-02）：9 个状态缺省 0 + total。
     *
     * @return 状态计数（保持契约顺序）
     */
    public Map<String, Object> merchantOrderStats() {
        UserPrincipal principal = UserContext.requireUser();
        Long merchantId = requireApprovedMerchantId(principal);
        List<OrderEntity> orders = orderMapper.selectList(new LambdaQueryWrapper<OrderEntity>()
                .select(OrderEntity::getStatus).eq(OrderEntity::getMerchantId, merchantId));
        Map<String, Long> counts = new HashMap<>();
        for (OrderEntity order : orders) {
            counts.merge(order.getStatus(), 1L, Long::sum);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        long total = 0;
        for (OrderStatus status : OrderStatus.values()) {
            long c = counts.getOrDefault(status.name(), 0L);
            result.put(status.name(), c);
            total += c;
        }
        result.put("total", total);
        return result;
    }

    /**
     * 管理员订单总览（G-01）：支持关键字、状态/分组、商家、日期（上海自然日）筛选。
     *
     * @param page        页码
     * @param size        每页条数
     * @param keyword     订单号关键字
     * @param status      精确状态（优先）
     * @param statusGroup 状态分组（支持 DISPATCH_ACTIVE）
     * @param merchantId  商家筛选
     * @param dateFrom    起始日期 yyyy-MM-dd（含）
     * @param dateTo      结束日期 yyyy-MM-dd（含）
     * @return 分页订单摘要
     */
    public PageResult<OrderSummaryVO> listAdminOrders(Integer page, Integer size, String keyword, String status,
                                                      String statusGroup, Long merchantId,
                                                      String dateFrom, String dateTo) {
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        LambdaQueryWrapper<OrderEntity> wrapper = new LambdaQueryWrapper<>();
        applyStatusFilter(wrapper, status, statusGroup, true);
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(OrderEntity::getOrderNo, keyword.trim());
        }
        if (merchantId != null) {
            wrapper.eq(OrderEntity::getMerchantId, merchantId);
        }
        LocalDateTime from = null;
        LocalDateTime toExclusive = null;
        try {
            if (dateFrom != null && !dateFrom.isBlank()) {
                from = TimeUtil.parseDate(dateFrom.trim()).atStartOfDay();
            }
            if (dateTo != null && !dateTo.isBlank()) {
                toExclusive = TimeUtil.parseDate(dateTo.trim()).plusDays(1).atStartOfDay();
            }
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, e.getMessage());
        }
        LocalDateTime tomorrow = TimeUtil.today().plusDays(1).atStartOfDay();
        if ((from != null && !from.isBefore(tomorrow)) || (toExclusive != null && toExclusive.isAfter(tomorrow))) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "下单日期不能晚于今天");
        }
        if (from != null && toExclusive != null && !from.isBefore(toExclusive)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "dateFrom 不能晚于 dateTo");
        }
        if (from != null) {
            wrapper.ge(OrderEntity::getCreatedAt, from);
        }
        if (toExclusive != null) {
            wrapper.lt(OrderEntity::getCreatedAt, toExclusive);
        }
        return pageOrders(p, wrapper);
    }

    /**
     * 待派队列（G-02）：status=READY，按 readyAt 升序（最多 100 条）。
     *
     * @return 待派订单摘要
     */
    public List<OrderSummaryVO> dispatchPending() {
        List<OrderEntity> orders = orderMapper.selectList(new LambdaQueryWrapper<OrderEntity>()
                .eq(OrderEntity::getStatus, OrderStatus.READY.name())
                .orderByAsc(OrderEntity::getReadyAt)
                .orderByAsc(OrderEntity::getId)
                .last("LIMIT 100"));
        return buildSummaries(orders);
    }

    /**
     * 进行中队列（G-03）：status in (ASSIGNED,DELIVERING,DELIVERED) 且存在活跃任务，按 assignedAt 升序。
     *
     * @return 进行中订单摘要
     */
    public List<OrderSummaryVO> dispatchActive() {
        List<OrderEntity> orders = orderMapper.selectList(new LambdaQueryWrapper<OrderEntity>()
                .in(OrderEntity::getStatus, OrderStatus.ASSIGNED.name(), OrderStatus.DELIVERING.name(),
                        OrderStatus.DELIVERED.name())
                .orderByAsc(OrderEntity::getAssignedAt)
                .orderByAsc(OrderEntity::getId));
        if (orders.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> orderIds = orders.stream().map(OrderEntity::getId).toList();
        List<DeliveryTask> activeTasks = taskMapper.selectList(new LambdaQueryWrapper<DeliveryTask>()
                .in(DeliveryTask::getOrderId, orderIds)
                .in(DeliveryTask::getStatus, TaskStatus.ACTIVE_STATUSES));
        Set<Long> activeOrderIds = new HashSet<>();
        for (DeliveryTask task : activeTasks) {
            activeOrderIds.add(task.getOrderId());
        }
        List<OrderEntity> filtered = new ArrayList<>();
        for (OrderEntity order : orders) {
            if (activeOrderIds.contains(order.getId())) {
                filtered.add(order);
            }
        }
        return buildSummaries(filtered);
    }

    // ==================== 可用操作 ====================

    /**
     * 按当前登录人的角色、归属与订单/任务状态实时计算 availableActions。
     *
     * @param vo        订单详情（含状态、taskStatus、droneStatus、reviewed、exceptionRecoverable 等）
     * @param principal 当前登录人
     * @return 可用操作
     */
    public OrderActionsVO computeActions(OrderDetailVO vo, UserPrincipal principal) {
        OrderActionsVO actions = new OrderActionsVO();
        boolean admin = principal.isAdmin();
        boolean customerOwner = principal.isCustomer() && principal.getUserId().equals(vo.getCustomerId());
        boolean merchantOwner = principal.isMerchant() && principal.getMerchantId() != null
                && principal.getMerchantId().equals(vo.getMerchantId());
        String status = vo.getStatus();
        String taskStatus = vo.getTaskStatus();
        String droneStatus = vo.getDroneStatus();

        if (merchantOwner) {
            boolean waitAccept = OrderStatus.WAIT_ACCEPT.name().equals(status);
            actions.setAccept(waitAccept);
            actions.setReject(waitAccept);
            actions.setReady(OrderStatus.ACCEPTED.name().equals(status));
        }
        if (customerOwner || admin) {
            actions.setCancel(OrderRules.canCancel(status, taskStatus, droneStatus));
        }
        if (customerOwner) {
            actions.setConfirmReceipt(OrderStatus.DELIVERED.name().equals(status));
            actions.setReview(OrderStatus.COMPLETED.name().equals(status) && !Boolean.TRUE.equals(vo.getReviewed()));
        }
        if (admin) {
            actions.setDispatch(OrderStatus.READY.name().equals(status));
            actions.setException(OrderRules.canRegisterException(status, taskStatus));
            if (OrderRules.isActiveTask(taskStatus)) {
                actions.setAdvanceEvents(OrderRules.allowedEvents(taskStatus));
            }
            if (OrderStatus.EXCEPTION.name().equals(status)) {
                List<String> resolve = new ArrayList<>();
                resolve.add("CLOSE");
                if (Boolean.TRUE.equals(vo.getExceptionRecoverable())) {
                    resolve.add("REOPEN");
                }
                actions.setResolveException(resolve);
            }
        }
        return actions;
    }

    // ==================== 内部：权限与装配 ====================

    /**
     * 数据归属校验：管理员可看全部；消费者仅本人；商家仅本店。越权统一 30001。
     *
     * @param order     订单
     * @param principal 当前登录人
     */
    public void assertCanView(OrderEntity order, UserPrincipal principal) {
        if (principal.isAdmin()) {
            return;
        }
        if (principal.isCustomer() && order.getCustomerId().equals(principal.getUserId())) {
            return;
        }
        if (principal.isMerchant() && principal.getMerchantId() != null
                && order.getMerchantId().equals(principal.getMerchantId())) {
            return;
        }
        throw new BusinessException(ErrorCode.DATA_FORBIDDEN, "无权访问该订单");
    }

    /**
     * 校验当前商家已通过审核并返回其商家 id。
     *
     * @param principal 当前登录人
     * @return 商家 id
     */
    private Long requireApprovedMerchantId(UserPrincipal principal) {
        if (!principal.isMerchant()) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
        }
        if (principal.getMerchantId() == null || !AuditStatus.APPROVED.name().equals(principal.getMerchantStatus())) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_APPROVED);
        }
        return principal.getMerchantId();
    }

    /**
     * 应用状态/状态分组筛选（status 精确匹配优先）。
     *
     * @param wrapper             查询条件
     * @param status              精确状态
     * @param statusGroup         分组
     * @param allowDispatchActive 是否允许 DISPATCH_ACTIVE
     */
    private void applyStatusFilter(LambdaQueryWrapper<OrderEntity> wrapper, String status, String statusGroup,
                                   boolean allowDispatchActive) {
        String s = trimToNull(status);
        String g = trimToNull(statusGroup);
        if (s != null && !OrderStatus.isValid(s)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "status 非法，仅支持 WAIT_ACCEPT/ACCEPTED/READY/ASSIGNED/DELIVERING/DELIVERED/COMPLETED/CANCELLED/EXCEPTION");
        }
        OrderStatusGroup group = null;
        if (g != null) {
            group = OrderStatusGroup.parse(g, allowDispatchActive);
            if (group == null) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                        "statusGroup 非法，仅支持 ACTIVE/COMPLETED/CLOSED" + (allowDispatchActive ? "/DISPATCH_ACTIVE" : ""));
            }
        }
        if (s != null) {
            wrapper.eq(OrderEntity::getStatus, s);
        } else if (group != null) {
            wrapper.in(OrderEntity::getStatus, group.getStatuses());
        }
    }

    /**
     * 通用订单分页（created_at 倒序、id 倒序）。
     *
     * @param p       分页参数
     * @param wrapper 筛选条件
     * @return 分页订单摘要
     */
    private PageResult<OrderSummaryVO> pageOrders(PageUtils.PageParam p, LambdaQueryWrapper<OrderEntity> wrapper) {
        wrapper.orderByDesc(OrderEntity::getCreatedAt).orderByDesc(OrderEntity::getId);
        Page<OrderEntity> result = orderMapper.selectPage(new Page<>(p.page(), p.size()), wrapper);
        return PageResult.of(buildSummaries(result.getRecords()), result.getTotal(), p.page(), p.size());
    }

    /**
     * 批量构造订单摘要。
     *
     * @param orders 订单实体
     * @return 摘要列表
     */
    public List<OrderSummaryVO> buildSummaries(List<OrderEntity> orders) {
        List<OrderSummaryVO> result = new ArrayList<>();
        if (orders == null || orders.isEmpty()) {
            return result;
        }
        OrderContext ctx = loadContext(orders);
        for (OrderEntity order : orders) {
            OrderSummaryVO vo = new OrderSummaryVO();
            fillSummary(vo, order, ctx);
            result.add(vo);
        }
        return result;
    }

    /**
     * 批量加载订单装配上下文（明细、最近任务、无人机、机巢、商家、用户、评价）。
     *
     * @param orders 订单实体
     * @return 装配上下文
     */
    private OrderContext loadContext(List<OrderEntity> orders) {
        OrderContext ctx = new OrderContext();
        List<Long> orderIds = orders.stream().map(OrderEntity::getId).toList();

        for (OrderItem item : orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                .in(OrderItem::getOrderId, orderIds).orderByAsc(OrderItem::getId))) {
            ctx.itemsByOrder.computeIfAbsent(item.getOrderId(), k -> new ArrayList<>()).add(item);
        }
        for (Review review : reviewMapper.selectList(new LambdaQueryWrapper<Review>().in(Review::getOrderId, orderIds))) {
            ctx.reviewByOrder.putIfAbsent(review.getOrderId(), review);
        }
        List<DeliveryTask> tasks = taskMapper.selectList(new LambdaQueryWrapper<DeliveryTask>()
                .in(DeliveryTask::getOrderId, orderIds).orderByDesc(DeliveryTask::getId));
        Set<Long> droneIds = new HashSet<>();
        Set<Long> nestIds = new HashSet<>();
        for (DeliveryTask task : tasks) {
            if (ctx.latestTaskByOrder.putIfAbsent(task.getOrderId(), task) == null) {
                // 首个即最新（按 id 倒序）
            }
            droneIds.add(task.getDroneId());
            nestIds.add(task.getNestId());
        }
        if (!droneIds.isEmpty()) {
            for (Drone drone : droneMapper.selectBatchIds(droneIds)) {
                ctx.droneById.put(drone.getId(), drone);
                nestIds.add(drone.getNestId());
            }
        }
        if (!nestIds.isEmpty()) {
            for (DroneNest nest : nestMapper.selectBatchIds(nestIds)) {
                ctx.nestById.put(nest.getId(), nest);
            }
        }
        Set<Long> merchantIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        for (OrderEntity order : orders) {
            merchantIds.add(order.getMerchantId());
            userIds.add(order.getCustomerId());
        }
        for (Merchant merchant : merchantMapper.selectBatchIds(merchantIds)) {
            ctx.merchantById.put(merchant.getId(), merchant);
        }
        for (SysUser user : sysUserMapper.selectBatchIds(userIds)) {
            ctx.userById.put(user.getId(), user);
        }
        return ctx;
    }

    /**
     * 填充订单摘要公共字段。
     *
     * @param vo    摘要/详情
     * @param order 订单实体
     * @param ctx   装配上下文
     */
    private void fillSummary(OrderSummaryVO vo, OrderEntity order, OrderContext ctx) {
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setCustomerId(order.getCustomerId());
        SysUser customer = ctx.userById.get(order.getCustomerId());
        vo.setCustomerNickname(customer == null ? null : customer.getNickname());
        vo.setMerchantId(order.getMerchantId());
        Merchant merchant = ctx.merchantById.get(order.getMerchantId());
        vo.setMerchantName(merchant == null ? null : merchant.getShopName());
        vo.setTotalAmount(NumUtil.money(order.getTotalAmount()));
        vo.setProductAmount(NumUtil.money(order.getProductAmount()));
        vo.setDeliveryFee(NumUtil.money(order.getDeliveryFee()));
        vo.setTotalWeightGrams(order.getTotalWeightGrams());
        vo.setStatus(order.getStatus());
        vo.setStatusLabel(OrderStatus.labelOf(order.getStatus()));
        List<OrderItem> items = ctx.itemsByOrder.getOrDefault(order.getId(), List.of());
        int itemCount = 0;
        for (OrderItem item : items) {
            itemCount += item.getQuantity() == null ? 0 : item.getQuantity();
        }
        vo.setItemCount(itemCount);
        vo.setCoverImage(items.isEmpty() ? null : items.get(0).getDishImage());
        vo.setItemSummary(buildItemSummary(items));
        vo.setReceiverAddress(order.getReceiverAddress());
        vo.setReceiverName(order.getReceiverName());
        vo.setCreatedAt(order.getCreatedAt());
        vo.setAcceptedAt(order.getAcceptedAt());
        vo.setReadyAt(order.getReadyAt());
        vo.setAssignedAt(order.getAssignedAt());
        vo.setDeliveringAt(order.getDeliveringAt());
        vo.setDeliveredAt(order.getDeliveredAt());
        vo.setCompletedAt(order.getCompletedAt());
        vo.setCancelledAt(order.getCancelledAt());
        vo.setExceptionAt(order.getExceptionAt());
        vo.setReviewed(ctx.reviewByOrder.containsKey(order.getId()));
        DeliveryTask task = ctx.latestTaskByOrder.get(order.getId());
        if (task != null) {
            vo.setTaskId(task.getId());
            vo.setTaskStatus(task.getStatus());
            vo.setDroneId(task.getDroneId());
            Drone drone = ctx.droneById.get(task.getDroneId());
            if (drone != null) {
                vo.setDroneCode(drone.getCode());
                vo.setDroneStatus(drone.getStatus());
            }
        }
    }

    /**
     * 构造订单详情（含明细、时间线、评价、无人机/任务与实时可用操作）。
     *
     * @param order     订单实体
     * @param ctx       装配上下文
     * @param principal 当前登录人
     * @return 订单详情
     */
    private OrderDetailVO buildDetail(OrderEntity order, OrderContext ctx, UserPrincipal principal) {
        OrderDetailVO vo = new OrderDetailVO();
        fillSummary(vo, order, ctx);
        vo.setRemark(order.getRemark());
        vo.setPayStatus(order.getPayStatus());
        vo.setPaymentNo(order.getPaymentNo());
        vo.setPaidAt(order.getPaidAt());
        vo.setRefundNo(order.getRefundNo());
        vo.setCancelReason(order.getCancelReason());
        vo.setExceptionReason(order.getExceptionReason());
        vo.setExceptionRecoverable(order.getExceptionRecoverable() != null && order.getExceptionRecoverable() == 1);
        vo.setReceiverPhone(order.getReceiverPhone());
        vo.setReceiverX(NumUtil.round(order.getReceiverX(), 2));
        vo.setReceiverY(NumUtil.round(order.getReceiverY(), 2));
        vo.setPickupName(order.getPickupName());
        vo.setPickupAddress(order.getPickupAddress());
        vo.setPickupX(NumUtil.round(order.getPickupX(), 2));
        vo.setPickupY(NumUtil.round(order.getPickupY(), 2));

        List<OrderItemVO> items = new ArrayList<>();
        for (OrderItem item : ctx.itemsByOrder.getOrDefault(order.getId(), List.of())) {
            OrderItemVO iv = new OrderItemVO();
            iv.setId(item.getId());
            iv.setDishId(item.getDishId());
            iv.setDishName(item.getDishName());
            iv.setDishImage(item.getDishImage());
            iv.setUnitPrice(NumUtil.money(item.getUnitPrice()));
            iv.setQuantity(item.getQuantity());
            iv.setWeightGrams(item.getWeightGrams());
            iv.setSubtotal(NumUtil.money(item.getSubtotal()));
            items.add(iv);
        }
        vo.setItems(items);

        Review review = ctx.reviewByOrder.get(order.getId());
        if (review != null) {
            List<ReviewVO> list = reviewService.buildReviewVOs(List.of(review));
            vo.setReview(list.isEmpty() ? null : list.get(0));
        }
        vo.setTimeline(buildTimeline(order.getId()));

        DeliveryTask task = ctx.latestTaskByOrder.get(order.getId());
        if (task != null) {
            OrderTaskVO tv = new OrderTaskVO();
            tv.setId(task.getId());
            tv.setTaskNo(task.getTaskNo());
            tv.setStatus(task.getStatus());
            tv.setStatusLabel(TaskStatus.labelOf(task.getStatus()));
            tv.setDroneId(task.getDroneId());
            tv.setNestId(task.getNestId());
            tv.setCreatedAt(task.getCreatedAt());
            tv.setStartedAt(task.getStartedAt());
            tv.setDeliveredAt(task.getDeliveredAt());
            tv.setReturnedAt(task.getReturnedAt());
            tv.setCompletedAt(task.getCompletedAt());
            vo.setTask(tv);
            Drone drone = ctx.droneById.get(task.getDroneId());
            if (drone != null) {
                OrderDroneVO dv = new OrderDroneVO();
                dv.setId(drone.getId());
                dv.setCode(drone.getCode());
                dv.setModel(drone.getModel());
                dv.setStatus(drone.getStatus());
                dv.setStatusLabel(DroneStatus.labelOf(drone.getStatus()));
                dv.setBatteryPercent(NumUtil.round(drone.getBatteryPercent(), 2));
                dv.setNestId(drone.getNestId());
                DroneNest nest = ctx.nestById.get(drone.getNestId());
                dv.setNestName(nest == null ? null : nest.getName());
                vo.setDrone(dv);
            }
        }
        vo.setAvailableActions(computeActions(vo, principal));
        return vo;
    }

    /**
     * 构造订单时间线（resource_type=ORDER，按时间升序）。
     *
     * @param orderId 订单 id
     * @return 时间线
     */
    public List<TimelineItemVO> buildTimeline(Long orderId) {
        List<StatusTransitionLog> logs = logMapper.selectList(new LambdaQueryWrapper<StatusTransitionLog>()
                .eq(StatusTransitionLog::getOrderId, orderId)
                .eq(StatusTransitionLog::getResourceType, "ORDER")
                .orderByAsc(StatusTransitionLog::getCreatedAt)
                .orderByAsc(StatusTransitionLog::getId));
        List<TimelineItemVO> timeline = new ArrayList<>();
        for (StatusTransitionLog log : logs) {
            TimelineItemVO item = new TimelineItemVO();
            item.setStatus(log.getToStatus());
            item.setStatusLabel(OrderStatus.labelOf(log.getToStatus()));
            item.setEvent(log.getEvent());
            item.setTime(log.getCreatedAt());
            item.setRemark(log.getRemark());
            item.setOperatorRole(log.getOperatorRole());
            timeline.add(item);
        }
        return timeline;
    }

    /**
     * 商品摘要：单种商品「名称 ×n」；多种商品「首个名称 ×n 等 {总件数} 件」。
     *
     * @param items 明细
     * @return 摘要
     */
    private String buildItemSummary(List<OrderItem> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        OrderItem first = items.get(0);
        int total = 0;
        for (OrderItem item : items) {
            total += item.getQuantity() == null ? 0 : item.getQuantity();
        }
        String base = first.getDishName() + " ×" + first.getQuantity();
        if (items.size() == 1) {
            return base;
        }
        return base + " 等 " + total + " 件";
    }

    /**
     * 写入状态流转日志。
     *
     * @param resourceType 资源类型
     * @param resourceId   资源 id
     * @param orderId      相关订单 id
     * @param from         迁移前状态
     * @param to           迁移后状态
     * @param event        事件编码
     * @param operatorId   操作人 id
     * @param operatorRole 操作角色
     * @param remark       备注
     * @param now          时间
     */
    private void insertLog(String resourceType, Long resourceId, Long orderId, String from, String to,
                           String event, Long operatorId, String operatorRole, String remark, LocalDateTime now) {
        StatusTransitionLog log = new StatusTransitionLog();
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setOrderId(orderId);
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setEvent(event);
        log.setOperatorId(operatorId);
        log.setOperatorRole(operatorRole);
        log.setRemark(remark);
        log.setCreatedAt(now);
        logMapper.insert(log);
    }

    /**
     * 生成 4 位随机数字。
     *
     * @return 4 位数字字符串
     */
    private static String random4() {
        return String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    /**
     * 空白转 null。
     *
     * @param value 原值
     * @return 去空白结果或 null
     */
    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 订单装配上下文。
     */
    private static class OrderContext {

        private final Map<Long, List<OrderItem>> itemsByOrder = new HashMap<>();
        private final Map<Long, DeliveryTask> latestTaskByOrder = new HashMap<>();
        private final Map<Long, Drone> droneById = new HashMap<>();
        private final Map<Long, DroneNest> nestById = new HashMap<>();
        private final Map<Long, Merchant> merchantById = new HashMap<>();
        private final Map<Long, SysUser> userById = new HashMap<>();
        private final Map<Long, Review> reviewByOrder = new HashMap<>();
    }
}
