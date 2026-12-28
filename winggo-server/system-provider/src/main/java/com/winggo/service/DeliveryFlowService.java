package com.winggo.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.NumUtil;
import com.winggo.common.OrderRules;
import com.winggo.common.TimeUtil;
import com.winggo.common.UserContext;
import com.winggo.common.UserPrincipal;
import com.winggo.common.enums.DroneStatus;
import com.winggo.common.enums.NestStatus;
import com.winggo.common.enums.OrderStatus;
import com.winggo.common.enums.TaskStatus;
import com.winggo.config.WinggoProperties;
import com.winggo.entity.DeliveryException;
import com.winggo.entity.DeliveryTask;
import com.winggo.entity.Drone;
import com.winggo.entity.DroneNest;
import com.winggo.entity.OrderEntity;
import com.winggo.entity.StatusTransitionLog;
import com.winggo.entity.TracePoint;
import com.winggo.mapper.DeliveryExceptionMapper;
import com.winggo.mapper.DeliveryTaskMapper;
import com.winggo.mapper.DroneMapper;
import com.winggo.mapper.DroneNestMapper;
import com.winggo.mapper.OrderMapper;
import com.winggo.mapper.StatusTransitionLogMapper;
import com.winggo.mapper.TracePointMapper;
import com.winggo.vo.CandidateListVO;
import com.winggo.vo.CandidateVO;
import com.winggo.vo.DispatchFailureVO;
import com.winggo.vo.DispatchResultVO;
import com.winggo.vo.TrackingVO;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 集中式订单/无人机/配送任务状态机与派单服务（FR-03 / FR-04 / FR-10）。
 *
 * <p>所有状态迁移均在本类中校验并写 status_transition_log（ORDER / DRONE / TASK 三线日志）；
 * 更新全部使用 WHERE status=? 条件更新，受影响行数不为 1 即抛错回滚；正常推进场景下
 * 订单、无人机、任务通过同一事务保持一致。派单使用 Redis 短锁 + 数据库条件更新双保险，
 * Redis 不可用时降级为纯数据库条件更新。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeliveryFlowService {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** 五个合法推进事件。 */
    private static final List<String> VALID_EVENTS = List.of(
            "START_DELIVERY", "BEGIN_LANDING", "CONFIRM_DELIVERED", "CONFIRM_RETURNED", "COMPLETE_CHARGING");

    /** 可幂等返回的订单状态。 */
    private static final List<String> IDEMPOTENT_STATUSES = List.of(
            OrderStatus.ASSIGNED.name(), OrderStatus.DELIVERING.name(),
            OrderStatus.DELIVERED.name(), OrderStatus.COMPLETED.name());

    private final OrderMapper orderMapper;
    private final DeliveryTaskMapper taskMapper;
    private final DroneMapper droneMapper;
    private final DroneNestMapper nestMapper;
    private final TracePointMapper tracePointMapper;
    private final DeliveryExceptionMapper exceptionMapper;
    private final StatusTransitionLogMapper logMapper;
    private final CandidateCalculator candidateCalculator;
    private final CacheService cacheService;
    private final RedisLockService redisLockService;
    private final WinggoProperties properties;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    // ==================== 商家履约（F-03 / F-04 / F-05） ====================

    /**
     * 商家接单：仅本店 WAIT_ACCEPT → ACCEPTED。
     *
     * @param orderId 订单 id
     */
    @Transactional
    public void acceptOrder(Long orderId) {
        UserPrincipal merchant = requireMerchant();
        OrderEntity order = requireOrder(orderId);
        requireOwnMerchant(order, merchant);
        if (!OrderStatus.WAIT_ACCEPT.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_INVALID,
                    "仅待接单订单可接单（当前状态：" + OrderStatus.labelOf(order.getStatus()) + "）");
        }
        LocalDateTime now = TimeUtil.now();
        int rows = orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.WAIT_ACCEPT.name())
                .set(OrderEntity::getStatus, OrderStatus.ACCEPTED.name())
                .set(OrderEntity::getAcceptedAt, now).set(OrderEntity::getUpdatedAt, now));
        if (rows != 1) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_INVALID, "订单状态已变化，接单失败");
        }
        insertLog("ORDER", orderId, orderId, OrderStatus.WAIT_ACCEPT.name(), OrderStatus.ACCEPTED.name(),
                "ORDER_ACCEPTED", merchant.getUserId(), "MERCHANT", "商家接单", now);
        cacheService.evictOrderAndDrone(orderId, null);
    }

    /**
     * 商家拒单：仅本店 WAIT_ACCEPT → CANCELLED；原因必填（1–200 字）；写模拟退款编号。
     *
     * @param orderId 订单 id
     * @param reason  拒单原因
     */
    @Transactional
    public void rejectOrder(Long orderId, String reason) {
        UserPrincipal merchant = requireMerchant();
        OrderEntity order = requireOrder(orderId);
        requireOwnMerchant(order, merchant);
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "拒单原因不能为空");
        }
        if (text.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "拒单原因最多 200 个字符");
        }
        if (!OrderStatus.WAIT_ACCEPT.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_INVALID,
                    "仅待接单订单可拒单（当前状态：" + OrderStatus.labelOf(order.getStatus()) + "）");
        }
        LocalDateTime now = TimeUtil.now();
        int rows = orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.WAIT_ACCEPT.name())
                .set(OrderEntity::getStatus, OrderStatus.CANCELLED.name())
                .set(OrderEntity::getCancelReason, text)
                .set(OrderEntity::getCancelledAt, now)
                .set(OrderEntity::getRefundNo, newRefundNo(now))
                .set(OrderEntity::getUpdatedAt, now));
        if (rows != 1) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_INVALID, "订单状态已变化，拒单失败");
        }
        insertLog("ORDER", orderId, orderId, OrderStatus.WAIT_ACCEPT.name(), OrderStatus.CANCELLED.name(),
                "ORDER_REJECTED", merchant.getUserId(), "MERCHANT", text, now);
        cacheService.evictOrderAndDrone(orderId, null);
    }

    /**
     * 商家上报出餐：仅本店 ACCEPTED → READY。
     *
     * @param orderId 订单 id
     */
    @Transactional
    public void readyOrder(Long orderId) {
        UserPrincipal merchant = requireMerchant();
        OrderEntity order = requireOrder(orderId);
        requireOwnMerchant(order, merchant);
        if (!OrderStatus.ACCEPTED.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_INVALID,
                    "仅已接单订单可上报出餐（当前状态：" + OrderStatus.labelOf(order.getStatus()) + "）");
        }
        LocalDateTime now = TimeUtil.now();
        int rows = orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.ACCEPTED.name())
                .set(OrderEntity::getStatus, OrderStatus.READY.name())
                .set(OrderEntity::getReadyAt, now).set(OrderEntity::getUpdatedAt, now));
        if (rows != 1) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_INVALID, "订单状态已变化，上报出餐失败");
        }
        insertLog("ORDER", orderId, orderId, OrderStatus.ACCEPTED.name(), OrderStatus.READY.name(),
                "ORDER_READY", merchant.getUserId(), "MERCHANT", "商家上报出餐，进入待派队列", now);
        cacheService.evictOrderAndDrone(orderId, null);
    }

    // ==================== 消费者/管理员取消（E-05）与确认收货（E-06） ====================

    /**
     * 取消订单：WAIT_ACCEPT/ACCEPTED/READY，或 ASSIGNED 且任务/无人机仍 LOADING（未起飞）。
     * ASSIGNED 时同一事务内订单→CANCELLED、任务→CANCELLED、无人机→STANDBY 并清空任务/载重。
     *
     * @param orderId 订单 id
     * @param reason  取消原因（可空）
     */
    @Transactional
    public void cancelOrder(Long orderId, String reason) {
        UserPrincipal principal = UserContext.requireUser();
        OrderEntity order = requireOrder(orderId);
        boolean admin = principal.isAdmin();
        boolean ownerCustomer = principal.isCustomer() && order.getCustomerId().equals(principal.getUserId());
        if (!admin && !ownerCustomer) {
            if (principal.isCustomer()) {
                throw new BusinessException(ErrorCode.DATA_FORBIDDEN, "无权取消他人的订单");
            }
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN, "当前角色不可取消订单");
        }
        String text = reason == null ? null : reason.trim();
        if (text != null && text.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "取消原因最多 200 个字符");
        }
        if (text == null || text.isEmpty()) {
            text = admin ? "管理员取消订单" : "用户主动取消";
        }

        String status = order.getStatus();
        boolean preTask = OrderStatus.WAIT_ACCEPT.name().equals(status)
                || OrderStatus.ACCEPTED.name().equals(status) || OrderStatus.READY.name().equals(status);
        DeliveryTask active = activeTask(orderId);
        DeliveryTask latest = active == null ? latestTask(orderId) : null;
        if (preTask) {
            if (active != null) {
                throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT, "订单存在活跃配送任务，暂不可取消，请刷新后重试");
            }
        } else if (OrderStatus.ASSIGNED.name().equals(status)) {
            if (active == null || !TaskStatus.LOADING.name().equals(active.getStatus())) {
                throw new BusinessException(ErrorCode.ORDER_CANCEL_NOT_ALLOWED, "订单已进入配送环节，不可取消");
            }
            Drone drone = droneMapper.selectById(active.getDroneId());
            if (drone == null || !DroneStatus.LOADING.name().equals(drone.getStatus())
                    || !active.getId().equals(drone.getCurrentTaskId())) {
                throw new BusinessException(ErrorCode.ORDER_CANCEL_NOT_ALLOWED, "订单已起飞或无人机状态异常，不可取消");
            }
        } else {
            throw new BusinessException(ErrorCode.ORDER_CANCEL_NOT_ALLOWED,
                    "当前状态不可取消（仅待接单/已接单/待派单/未起飞的已派单可取消）");
        }

        LocalDateTime now = TimeUtil.now();
        String role = admin ? "ADMIN" : "CUSTOMER";
        String refundNo = newRefundNo(now);
        int orderRows = orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, status)
                .set(OrderEntity::getStatus, OrderStatus.CANCELLED.name())
                .set(OrderEntity::getCancelReason, text)
                .set(OrderEntity::getCancelledAt, now)
                .set(OrderEntity::getRefundNo, refundNo)
                .set(OrderEntity::getUpdatedAt, now));
        if (orderRows != 1) {
            throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT, "订单状态已变化，取消失败");
        }

        if (active != null) {
            Drone drone = droneMapper.selectById(active.getDroneId());
            int taskRows = taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                    .eq(DeliveryTask::getId, active.getId()).eq(DeliveryTask::getStatus, TaskStatus.LOADING.name())
                    .set(DeliveryTask::getStatus, TaskStatus.CANCELLED.name())
                    .set(DeliveryTask::getCancelledAt, now)
                    .set(DeliveryTask::getCancelReason, text)
                    .set(DeliveryTask::getUpdatedAt, now));
            if (taskRows != 1) {
                throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT, "配送任务状态已变化，取消失败");
            }
            int droneRows = droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                    .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, DroneStatus.LOADING.name())
                    .eq(Drone::getCurrentTaskId, active.getId())
                    .set(Drone::getStatus, DroneStatus.STANDBY.name())
                    .set(Drone::getCurrentLoadGrams, 0)
                    .set(Drone::getCurrentTaskId, null)
                    .set(Drone::getUpdatedAt, now));
            if (droneRows != 1) {
                throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT, "无人机状态已变化，取消失败");
            }
            insertLog("ORDER", orderId, orderId, OrderStatus.ASSIGNED.name(), OrderStatus.CANCELLED.name(),
                    "ORDER_CANCELLED", principal.getUserId(), role, text, now);
            insertLog("TASK", active.getId(), orderId, TaskStatus.LOADING.name(), TaskStatus.CANCELLED.name(),
                    "TASK_CANCELLED", principal.getUserId(), role, text, now);
            insertLog("DRONE", drone.getId(), orderId, DroneStatus.LOADING.name(), DroneStatus.STANDBY.name(),
                    "DRONE_STANDBY", principal.getUserId(), role, "订单取消，释放无人机", now);
            cacheService.evictOrderAndDrone(orderId, drone.getId());
        } else {
            insertLog("ORDER", orderId, orderId, status, OrderStatus.CANCELLED.name(),
                    "ORDER_CANCELLED", principal.getUserId(), role, text, now);
            cacheService.evictOrderAndDrone(orderId, null);
        }
        if (latest != null) {
            // 仅历史任务（例如异常恢复后的旧 CANCELLED 任务）：不修改，仅保留历史
            log.debug("订单 {} 取消时存在历史任务 {}（状态 {}），保持历史记录不变", orderId, latest.getId(), latest.getStatus());
        }
    }

    /**
     * 消费者确认收货：仅本人 DELIVERED → COMPLETED；重复确认 50010。
     *
     * @param orderId 订单 id
     */
    @Transactional
    public void confirmReceipt(Long orderId) {
        UserPrincipal principal = UserContext.requireUser();
        if (!principal.isCustomer()) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN, "仅消费者本人可确认收货");
        }
        OrderEntity order = requireOrder(orderId);
        if (!order.getCustomerId().equals(principal.getUserId())) {
            throw new BusinessException(ErrorCode.DATA_FORBIDDEN, "无权确认他人订单");
        }
        if (OrderStatus.COMPLETED.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.ORDER_ALREADY_CONFIRMED);
        }
        if (!OrderStatus.DELIVERED.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.ORDER_STATUS_INVALID,
                    "仅已送达订单可确认收货（当前状态：" + OrderStatus.labelOf(order.getStatus()) + "）");
        }
        LocalDateTime now = TimeUtil.now();
        int rows = orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.DELIVERED.name())
                .set(OrderEntity::getStatus, OrderStatus.COMPLETED.name())
                .set(OrderEntity::getCompletedAt, now).set(OrderEntity::getUpdatedAt, now));
        if (rows != 1) {
            OrderEntity latest = orderMapper.selectById(orderId);
            if (latest != null && OrderStatus.COMPLETED.name().equals(latest.getStatus())) {
                throw new BusinessException(ErrorCode.ORDER_ALREADY_CONFIRMED);
            }
            throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT, "订单状态已变化，请刷新后重试");
        }
        insertLog("ORDER", orderId, orderId, OrderStatus.DELIVERED.name(), OrderStatus.COMPLETED.name(),
                "ORDER_CONFIRMED", principal.getUserId(), "CUSTOMER", "消费者确认收货", now);
        cacheService.evictOrderAndDrone(orderId, null);
    }

    // ==================== 派单（G-04 / G-05 / G-06） ====================

    /**
     * 候选无人机列表（G-04）：订单必须为 READY，否则 60001；返回全部候选及逐机原因。
     *
     * @param orderId 订单 id
     * @return 候选列表
     */
    public CandidateListVO candidates(Long orderId) {
        requireAdmin();
        OrderEntity order = requireOrder(orderId);
        if (!OrderStatus.READY.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.DISPATCH_ORDER_NOT_READY);
        }
        return candidateCalculator.compute(order);
    }

    /**
     * 自动派单（G-05）：Redis 短锁 + 数据库条件更新；无候选 409/60000（data=DispatchFailureVO）；
     * 已派单重复请求返回幂等成功；锁被占用时回读订单，已派则幂等，否则 60002。
     *
     * @param orderId 订单 id
     * @return 派单结果
     */
    public DispatchResultVO autoDispatch(Long orderId) {
        return dispatch(orderId, requireAdmin());
    }

    // Package-private entry points are only used by the teaching simulator.
    void dispatchFromTimer(Long orderId) {
        dispatch(orderId, null);
    }

    private DispatchResultVO dispatch(Long orderId, UserPrincipal admin) {
        OrderEntity order = requireOrder(orderId);
        DispatchResultVO fast = tryIdempotentResult(order);
        if (fast != null) {
            return fast;
        }
        if (!OrderStatus.READY.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.DISPATCH_ORDER_NOT_READY);
        }
        RedisLockService.LockToken lock = redisLockService.tryLock(RedisLockService.KEY_DISPATCH_LOCK + orderId);
        if (lock.busy()) {
            OrderEntity again = orderMapper.selectById(orderId);
            DispatchResultVO replay = tryIdempotentResult(again);
            if (replay != null) {
                return replay;
            }
            throw new BusinessException(ErrorCode.DISPATCH_IN_PROGRESS);
        }
        try {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            DispatchResultVO result = tx.execute(status -> doDispatch(orderId, null, admin, false));
            if (result == null) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "派单失败");
            }
            return result;
        } catch (ConcurrencyFailureException e) {
            // 数据库死锁/锁等待超时等并发失败统一转 409/60003（契约：派单并发冲突）
            log.warn("自动派单并发冲突（数据库锁竞争）：orderId={}，{}", orderId, e.getMessage());
            throw new BusinessException(ErrorCode.DISPATCH_CONFLICT);
        } finally {
            redisLockService.unlock(lock);
        }
    }

    /**
     * 人工选择无人机派单（G-06）：仅 READY 订单；仅 eligible 无人机；不满足 409/60004（data 含候选与原因）。
     *
     * @param orderId 订单 id
     * @param droneId 目标无人机 id
     * @return 派单结果
     */
    public DispatchResultVO assignDispatch(Long orderId, Long droneId) {
        UserPrincipal admin = requireAdmin();
        if (droneId == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "droneId 不能为空");
        }
        OrderEntity order = requireOrder(orderId);
        DispatchResultVO fast = tryIdempotentResult(order);
        if (fast != null) {
            return fast;
        }
        if (!OrderStatus.READY.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.DISPATCH_ORDER_NOT_READY);
        }
        RedisLockService.LockToken lock = redisLockService.tryLock(RedisLockService.KEY_DISPATCH_LOCK + orderId);
        if (lock.busy()) {
            OrderEntity again = orderMapper.selectById(orderId);
            DispatchResultVO replay = tryIdempotentResult(again);
            if (replay != null) {
                return replay;
            }
            throw new BusinessException(ErrorCode.DISPATCH_IN_PROGRESS);
        }
        try {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            DispatchResultVO result = tx.execute(status -> doDispatch(orderId, droneId, admin, true));
            if (result == null) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "派单失败");
            }
            return result;
        } catch (ConcurrencyFailureException e) {
            log.warn("人工派单并发冲突（数据库锁竞争）：orderId={}，{}", orderId, e.getMessage());
            throw new BusinessException(ErrorCode.DISPATCH_CONFLICT);
        } finally {
            redisLockService.unlock(lock);
        }
    }

    /**
     * 派单事务体：重新校验 → 计算候选 → 条件更新订单/无人机 + 插入任务 → 初始轨迹 1–5 → 三线日志。
     *
     * @param orderId  订单 id
     * @param droneId  人工指定无人机 id（自动派单为 null）
     * @param admin    操作管理员
     * @param manual   是否人工派单
     * @return 派单结果
     */
    private DispatchResultVO doDispatch(Long orderId, Long droneId, UserPrincipal admin, boolean manual) {
        OrderEntity order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        DispatchResultVO already = tryIdempotentResult(order);
        if (already != null) {
            return already;
        }
        if (!OrderStatus.READY.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.DISPATCH_ORDER_NOT_READY);
        }
        if (FlightPlan.expired(order.getReadyAt(), TimeUtil.now())) {
            throw new BusinessException(ErrorCode.DISPATCH_ORDER_NOT_READY, "餐品出餐时间已过期，请先处理订单异常");
        }
        long activeCount = taskMapper.selectCount(new LambdaQueryWrapper<DeliveryTask>()
                .eq(DeliveryTask::getOrderId, orderId).in(DeliveryTask::getStatus, TaskStatus.ACTIVE_STATUSES));
        if (activeCount > 0) {
            throw new BusinessException(ErrorCode.DISPATCH_CONFLICT, "订单已存在活跃配送任务");
        }

        CandidateListVO candidateList = candidateCalculator.compute(order);
        CandidateVO chosen;
        if (manual) {
            CandidateVO target = candidateList.getCandidates().stream()
                    .filter(c -> Objects.equals(c.getDroneId(), droneId)).findFirst().orElse(null);
            if (target == null) {
                throw new BusinessException(ErrorCode.CANDIDATE_DRONE_NOT_FOUND);
            }
            if (!Boolean.TRUE.equals(target.getEligible())) {
                throw new BusinessException(ErrorCode.DRONE_NOT_ELIGIBLE,
                        "所选无人机不满足派单条件：" + String.join("；", target.getReasons()),
                        buildAssignFailureData(order, target));
            }
            chosen = target;
        } else {
            chosen = candidateList.getCandidates().stream()
                    .filter(c -> Boolean.TRUE.equals(c.getEligible())).findFirst().orElse(null);
            if (chosen == null) {
                throw new BusinessException(ErrorCode.DISPATCH_NO_CANDIDATE,
                        "无满足条件的无人机：请检查无人机状态、所属机巢、电量与载重",
                        buildFailure(order, candidateList));
            }
        }

        Drone drone = droneMapper.selectById(chosen.getDroneId());
        DroneNest nest = drone == null ? null : nestMapper.selectById(drone.getNestId());
        if (drone == null || nest == null) {
            throw new BusinessException(ErrorCode.CANDIDATE_DRONE_NOT_FOUND);
        }
        LocalDateTime now = TimeUtil.now();
        Long adminId = admin == null ? null : admin.getUserId();

        // 1) 条件更新订单 READY → ASSIGNED
        int orderRows = orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.READY.name())
                .set(OrderEntity::getStatus, OrderStatus.ASSIGNED.name())
                .set(OrderEntity::getAssignedAt, now)
                .set(OrderEntity::getUpdatedAt, now));
        if (orderRows != 1) {
            throw new BusinessException(ErrorCode.DISPATCH_CONFLICT);
        }

        // 2) 先条件更新无人机 STANDBY → LOADING（先取得无人机行排他锁；暂不绑定任务）。
        //    说明：若先插 delivery_task，外键检查会对 drone 行加共享锁；两个订单并发抢同一架机时
        //    双方都持共享锁再升级排他锁会触发 InnoDB 死锁。先更新无人机可把竞争串行化：
        //    后到事务在行锁上等待，前者提交后其 WHERE status='STANDBY' 条件不再成立 → 0 行 → 60003。
        int droneRows = droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, DroneStatus.STANDBY.name())
                .set(Drone::getStatus, DroneStatus.LOADING.name())
                .setSql("current_load_grams = current_load_grams + " + order.getTotalWeightGrams())
                .setSql("version = version + 1")
                .set(Drone::getUpdatedAt, now));
        if (droneRows != 1) {
            throw new BusinessException(ErrorCode.DISPATCH_CONFLICT, "所选无人机已被占用，请刷新候选后重试");
        }

        // 3) 插入配送任务（active_order_id 生成列唯一索引兜底）
        DeliveryTask task = new DeliveryTask();
        task.setTaskNo(newTaskNo(now));
        task.setOrderId(orderId);
        task.setDroneId(drone.getId());
        task.setNestId(nest.getId());
        task.setStatus(TaskStatus.LOADING.name());
        task.setCreatedAt(now);
        task.setUpdatedAt(now);
        try {
            taskMapper.insert(task);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.DISPATCH_CONFLICT, "订单已存在活跃配送任务或任务号冲突");
        }

        // 3.1) 绑定当前任务（同一事务内；条件保证未被其他任务占用）
        int bindRows = droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                .eq(Drone::getId, drone.getId())
                .eq(Drone::getStatus, DroneStatus.LOADING.name())
                .isNull(Drone::getCurrentTaskId)
                .set(Drone::getCurrentTaskId, task.getId()));
        if (bindRows != 1) {
            throw new BusinessException(ErrorCode.DISPATCH_CONFLICT, "无人机任务绑定冲突，请刷新后重试");
        }

        // 4) 初始轨迹 1–5（机巢 → 取餐点，停在取餐点）
        List<TrackingVO.RoutePoint> route = RouteBuilder.buildRoute(nest.getX(), nest.getY(),
                order.getPickupX(), order.getPickupY(), order.getReceiverX(), order.getReceiverY());
        appendTrace(order, task, drone, route, 1, 5, now, nest.getName(), order.getPickupName());

        // 5) 三线状态日志
        String remark = (manual ? "人工派单：" : "自动派单：") + drone.getCode();
        insertLog("ORDER", orderId, orderId, OrderStatus.READY.name(), OrderStatus.ASSIGNED.name(),
                "ORDER_DISPATCHED", adminId, adminId == null ? "SYSTEM" : "ADMIN", remark, now);
        insertLog("TASK", task.getId(), orderId, null, TaskStatus.LOADING.name(),
                "TASK_CREATED", adminId, adminId == null ? "SYSTEM" : "ADMIN", "创建配送任务 " + task.getTaskNo(), now);
        insertLog("DRONE", drone.getId(), orderId, DroneStatus.STANDBY.name(), DroneStatus.LOADING.name(),
                "DRONE_LOADING", adminId, adminId == null ? "SYSTEM" : "ADMIN", remark, now);

        // 6) 缓存失效（事务提交后）
        cacheService.evictOrderAndDrone(orderId, drone.getId());

        DispatchResultVO vo = new DispatchResultVO();
        vo.setSuccess(Boolean.TRUE);
        vo.setIdempotent(Boolean.FALSE);
        vo.setOrderId(orderId);
        vo.setOrderNo(order.getOrderNo());
        vo.setTaskId(task.getId());
        vo.setTaskNo(task.getTaskNo());
        vo.setDroneId(drone.getId());
        vo.setDroneCode(drone.getCode());
        vo.setDroneStatus(DroneStatus.LOADING.name());
        vo.setDroneBatteryPercent(NumUtil.round(drone.getBatteryPercent(), 2));
        vo.setAssignedAt(now);
        vo.setMessage(remark + "，派单成功");
        return vo;
    }

    // ==================== 配送推进（G-07） ====================

    /**
     * 手动推进配送状态（G-07）：五事件集中校验；条件更新 0 行 → 80002；非法/重复 → 80001；
     * 无活跃任务 → 80003。按阶段扣电与追加轨迹（1–5 派单已写；6–9 起飞；10–11 降落；12–16 返航）。
     *
     * @param orderId 订单 id
     * @param event   事件编码
     * @param remark  备注（可空）
     */
    @Transactional
    public void advance(Long orderId, String event, String remark) {
        advance(orderId, event, remark, requireAdmin(), null);
    }

    @Transactional
    void advanceFromTimer(Long orderId, Long taskId, String event) {
        advance(orderId, event, null, null, taskId);
    }

    private void advance(Long orderId, String event, String remark, UserPrincipal admin, Long expectedTask) {
        String ev = event == null ? "" : event.trim();
        if (!VALID_EVENTS.contains(ev)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "event 非法，仅支持 START_DELIVERY/BEGIN_LANDING/CONFIRM_DELIVERED/CONFIRM_RETURNED/COMPLETE_CHARGING");
        }
        String rem = remark == null ? null : remark.trim();
        if (rem != null && rem.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "备注最多 200 个字符");
        }
        OrderEntity order = requireOrder(orderId);
        DeliveryTask task = activeTask(orderId);
        if (task == null || (expectedTask != null && !expectedTask.equals(task.getId()))) {
            throw new BusinessException(ErrorCode.ORDER_NO_ACTIVE_TASK);
        }
        Drone drone = droneMapper.selectById(task.getDroneId());
        if (drone == null) {
            throw new BusinessException(ErrorCode.DRONE_NOT_FOUND);
        }
        DroneNest nest = nestMapper.selectById(task.getNestId());
        if (nest == null) {
            throw new BusinessException(ErrorCode.NEST_NOT_FOUND);
        }
        LocalDateTime now = TimeUtil.now();
        Long adminId = admin == null ? null : admin.getUserId();
        WinggoProperties.Dispatch cfg = properties.getDispatch();
        String taskStatus = task.getStatus();
        String orderStatus = order.getStatus();
        String droneStatus = drone.getStatus();

        switch (ev) {
            case "START_DELIVERY" -> {
                if (!TaskStatus.LOADING.name().equals(taskStatus) || !OrderStatus.ASSIGNED.name().equals(orderStatus)
                        || !DroneStatus.LOADING.name().equals(droneStatus)) {
                    throw advanceNotAllowed(ev, taskStatus);
                }
                double rawOutbound = RouteBuilder.rawDistance(nest.getX(), nest.getY(), order.getPickupX(), order.getPickupY())
                        + RouteBuilder.rawDistance(order.getPickupX(), order.getPickupY(), order.getReceiverX(), order.getReceiverY());
                BigDecimal delta = EnergyMath.startDeliveryDelta(cfg.getTakeoffEnergyPercent(), cfg.getEnergyPer100Units(), rawOutbound);
                BigDecimal newBattery = EnergyMath.applyDelta(drone.getBatteryPercent(), delta);
                if (orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                        .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.ASSIGNED.name())
                        .set(OrderEntity::getStatus, OrderStatus.DELIVERING.name())
                        .set(OrderEntity::getDeliveringAt, now).set(OrderEntity::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                if (taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                        .eq(DeliveryTask::getId, task.getId()).eq(DeliveryTask::getStatus, TaskStatus.LOADING.name())
                        .set(DeliveryTask::getStatus, TaskStatus.DELIVERING.name())
                        .set(DeliveryTask::getStartedAt, now).set(DeliveryTask::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                if (droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                        .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, DroneStatus.LOADING.name())
                        .eq(Drone::getCurrentTaskId, task.getId())
                        .set(Drone::getStatus, DroneStatus.DELIVERING.name())
                        .set(Drone::getBatteryPercent, newBattery).set(Drone::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                appendTrace(order, task, drone, RouteBuilder.buildRoute(nest.getX(), nest.getY(),
                        order.getPickupX(), order.getPickupY(), order.getReceiverX(), order.getReceiverY()),
                        6, 9, now, nest.getName(), order.getPickupName());
                String text = rem == null || rem.isEmpty() ? "装餐完成，无人机起飞" : rem;
                insertLog("ORDER", orderId, orderId, OrderStatus.ASSIGNED.name(), OrderStatus.DELIVERING.name(),
                        "DELIVERY_STARTED", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
                insertLog("TASK", task.getId(), orderId, TaskStatus.LOADING.name(), TaskStatus.DELIVERING.name(),
                        "TASK_DELIVERING", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
                insertLog("DRONE", drone.getId(), orderId, DroneStatus.LOADING.name(), DroneStatus.DELIVERING.name(),
                        "DRONE_DELIVERING", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
            }
            case "BEGIN_LANDING" -> {
                if (!TaskStatus.DELIVERING.name().equals(taskStatus) || !OrderStatus.DELIVERING.name().equals(orderStatus)
                        || !DroneStatus.DELIVERING.name().equals(droneStatus)) {
                    throw advanceNotAllowed(ev, taskStatus);
                }
                BigDecimal newBattery = EnergyMath.applyDelta(drone.getBatteryPercent(),
                        EnergyMath.landingDelta(cfg.getLandingEnergyPercent()));
                if (taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                        .eq(DeliveryTask::getId, task.getId()).eq(DeliveryTask::getStatus, TaskStatus.DELIVERING.name())
                        .set(DeliveryTask::getStatus, TaskStatus.LANDING.name())
                        .set(DeliveryTask::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                if (droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                        .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, DroneStatus.DELIVERING.name())
                        .eq(Drone::getCurrentTaskId, task.getId())
                        .set(Drone::getStatus, DroneStatus.LANDING.name())
                        .set(Drone::getBatteryPercent, newBattery).set(Drone::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                appendTrace(order, task, drone, RouteBuilder.buildRoute(nest.getX(), nest.getY(),
                        order.getPickupX(), order.getPickupY(), order.getReceiverX(), order.getReceiverY()),
                        10, 11, now, nest.getName(), order.getPickupName());
                String text = rem == null || rem.isEmpty() ? "开始降落" : rem;
                insertLog("TASK", task.getId(), orderId, TaskStatus.DELIVERING.name(), TaskStatus.LANDING.name(),
                        "TASK_LANDING", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
                insertLog("DRONE", drone.getId(), orderId, DroneStatus.DELIVERING.name(), DroneStatus.LANDING.name(),
                        "DRONE_LANDING", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
            }
            case "CONFIRM_DELIVERED" -> {
                if (!TaskStatus.LANDING.name().equals(taskStatus) || !OrderStatus.DELIVERING.name().equals(orderStatus)
                        || !DroneStatus.LANDING.name().equals(droneStatus)) {
                    throw advanceNotAllowed(ev, taskStatus);
                }
                if (orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                        .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.DELIVERING.name())
                        .set(OrderEntity::getStatus, OrderStatus.DELIVERED.name())
                        .set(OrderEntity::getDeliveredAt, now).set(OrderEntity::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                if (taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                        .eq(DeliveryTask::getId, task.getId()).eq(DeliveryTask::getStatus, TaskStatus.LANDING.name())
                        .set(DeliveryTask::getStatus, TaskStatus.RETURNING.name())
                        .set(DeliveryTask::getDeliveredAt, now).set(DeliveryTask::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                if (droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                        .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, DroneStatus.LANDING.name())
                        .eq(Drone::getCurrentTaskId, task.getId())
                        .set(Drone::getStatus, DroneStatus.RETURNING.name())
                        .set(Drone::getCurrentLoadGrams, 0)
                        .set(Drone::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                String text = rem == null || rem.isEmpty() ? "无人机降落并确认送达" : rem;
                insertLog("ORDER", orderId, orderId, OrderStatus.DELIVERING.name(), OrderStatus.DELIVERED.name(),
                        "ORDER_DELIVERED", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
                insertLog("TASK", task.getId(), orderId, TaskStatus.LANDING.name(), TaskStatus.RETURNING.name(),
                        "TASK_RETURNING", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
                insertLog("DRONE", drone.getId(), orderId, DroneStatus.LANDING.name(), DroneStatus.RETURNING.name(),
                        "DRONE_RETURNING", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
            }
            case "CONFIRM_RETURNED" -> {
                boolean orderOk = OrderStatus.DELIVERED.name().equals(orderStatus) || OrderStatus.COMPLETED.name().equals(orderStatus);
                if (!TaskStatus.RETURNING.name().equals(taskStatus) || !DroneStatus.RETURNING.name().equals(droneStatus) || !orderOk) {
                    throw advanceNotAllowed(ev, taskStatus);
                }
                double rawReturn = RouteBuilder.rawDistance(order.getReceiverX(), order.getReceiverY(), nest.getX(), nest.getY());
                BigDecimal newBattery = EnergyMath.applyDelta(drone.getBatteryPercent(),
                        EnergyMath.returnDelta(cfg.getEnergyPer100Units(), rawReturn));
                if (taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                        .eq(DeliveryTask::getId, task.getId()).eq(DeliveryTask::getStatus, TaskStatus.RETURNING.name())
                        .set(DeliveryTask::getStatus, TaskStatus.CHARGING.name())
                        .set(DeliveryTask::getReturnedAt, now).set(DeliveryTask::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                if (droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                        .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, DroneStatus.RETURNING.name())
                        .eq(Drone::getCurrentTaskId, task.getId())
                        .set(Drone::getStatus, DroneStatus.CHARGING.name())
                        .set(Drone::getBatteryPercent, newBattery).set(Drone::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                appendTrace(order, task, drone, RouteBuilder.buildRoute(nest.getX(), nest.getY(),
                        order.getPickupX(), order.getPickupY(), order.getReceiverX(), order.getReceiverY()),
                        12, 16, now, nest.getName(), order.getPickupName());
                String text = rem == null || rem.isEmpty() ? "返航到达，开始充电" : rem;
                insertLog("TASK", task.getId(), orderId, TaskStatus.RETURNING.name(), TaskStatus.CHARGING.name(),
                        "TASK_CHARGING", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
                insertLog("DRONE", drone.getId(), orderId, DroneStatus.RETURNING.name(), DroneStatus.CHARGING.name(),
                        "DRONE_CHARGING", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
            }
            case "COMPLETE_CHARGING" -> {
                boolean orderOk = OrderStatus.DELIVERED.name().equals(orderStatus) || OrderStatus.COMPLETED.name().equals(orderStatus);
                if (!TaskStatus.CHARGING.name().equals(taskStatus) || !DroneStatus.CHARGING.name().equals(droneStatus) || !orderOk) {
                    throw advanceNotAllowed(ev, taskStatus);
                }
                BigDecimal targetBattery = NumUtil.clampBattery(cfg.getChargingTargetPercent());
                if (taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                        .eq(DeliveryTask::getId, task.getId()).eq(DeliveryTask::getStatus, TaskStatus.CHARGING.name())
                        .set(DeliveryTask::getStatus, TaskStatus.COMPLETED.name())
                        .set(DeliveryTask::getCompletedAt, now).set(DeliveryTask::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                if (droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                        .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, DroneStatus.CHARGING.name())
                        .eq(Drone::getCurrentTaskId, task.getId())
                        .set(Drone::getStatus, DroneStatus.STANDBY.name())
                        .set(Drone::getBatteryPercent, targetBattery)
                        .set(Drone::getCurrentLoadGrams, 0)
                        .set(Drone::getCurrentTaskId, null)
                        .set(Drone::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                String text = rem == null || rem.isEmpty() ? "充电完成，无人机恢复待命" : rem;
                insertLog("TASK", task.getId(), orderId, TaskStatus.CHARGING.name(), TaskStatus.COMPLETED.name(),
                        "TASK_COMPLETED", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
                insertLog("DRONE", drone.getId(), orderId, DroneStatus.CHARGING.name(), DroneStatus.STANDBY.name(),
                        "DRONE_STANDBY", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
            }
            default -> throw new BusinessException(ErrorCode.VALIDATION_FAILED, "不支持的事件：" + ev);
        }
        cacheService.evictOrderAndDrone(orderId, drone.getId());
    }

    // ==================== 异常登记 / 恢复 / 关闭（G-08 / G-09） ====================

    /**
     * 登记配送异常（G-08）：
     * READY（无任务）→ 仅订单 EXCEPTION，可恢复；
     * ASSIGNED（LOADING）→ 订单 EXCEPTION、任务 EXCEPTION、无人机回 STANDBY 并清空任务/载重，可恢复；
     * DELIVERING（DELIVERING/LANDING）→ 订单/任务 EXCEPTION、无人机 RETURNING 安全返航，不可恢复。
     *
     * @param orderId 订单 id
     * @param reason  异常原因（1–200 字）
     */
    @Transactional
    public void registerException(Long orderId, String reason) {
        registerException(orderId, reason, requireAdmin());
    }

    @Transactional
    void expireFromTimer(Long orderId) {
        registerException(orderId, "出餐已跨日或等待派单超过30分钟，请核实餐品后处理", null);
    }

    private void registerException(Long orderId, String reason, UserPrincipal admin) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "异常原因不能为空");
        }
        if (text.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "异常原因最多 200 个字符");
        }
        OrderEntity order = requireOrder(orderId);
        String orderStatus = order.getStatus();
        Long adminId = admin == null ? null : admin.getUserId();
        LocalDateTime now = TimeUtil.now();

        if (admin == null && (!OrderStatus.READY.name().equals(orderStatus)
                || !FlightPlan.expired(order.getReadyAt(), now))) return;
        boolean recoverable;
        String stage;
        DeliveryTask linkedTask;
        Drone drone = null;
        String droneEvent = null;
        String droneOld = null;
        String droneNew = null;
        boolean releaseDrone = false;

        if (OrderStatus.READY.name().equals(orderStatus)) {
            DeliveryTask latest = latestTask(orderId);
            if (latest != null && OrderRules.isActiveTask(latest.getStatus())) {
                throw new BusinessException(ErrorCode.ORDER_EXCEPTION_NOT_ALLOWED, "订单存在活跃任务，当前状态不可登记异常");
            }
            stage = "READY";
            recoverable = true;
            linkedTask = null;
        } else if (OrderStatus.ASSIGNED.name().equals(orderStatus)) {
            DeliveryTask active = activeTask(orderId);
            if (active == null || !TaskStatus.LOADING.name().equals(active.getStatus())) {
                throw new BusinessException(ErrorCode.ORDER_EXCEPTION_NOT_ALLOWED, "仅未起飞的已派单订单可登记异常");
            }
            drone = droneMapper.selectById(active.getDroneId());
            if (drone == null || !DroneStatus.LOADING.name().equals(drone.getStatus())
                    || !active.getId().equals(drone.getCurrentTaskId())) {
                throw new BusinessException(ErrorCode.ORDER_EXCEPTION_NOT_ALLOWED, "无人机/任务状态异常，当前不可登记异常");
            }
            stage = "ASSIGNED";
            recoverable = true;
            linkedTask = active;
            droneOld = DroneStatus.LOADING.name();
            droneNew = DroneStatus.STANDBY.name();
            droneEvent = "DRONE_STANDBY";
            releaseDrone = true;
        } else if (OrderStatus.DELIVERING.name().equals(orderStatus)) {
            DeliveryTask active = activeTask(orderId);
            if (active == null || !(TaskStatus.DELIVERING.name().equals(active.getStatus())
                    || TaskStatus.LANDING.name().equals(active.getStatus()))) {
                throw new BusinessException(ErrorCode.ORDER_EXCEPTION_NOT_ALLOWED, "当前配送阶段不可登记异常");
            }
            drone = droneMapper.selectById(active.getDroneId());
            if (drone == null || !(DroneStatus.DELIVERING.name().equals(drone.getStatus())
                    || DroneStatus.LANDING.name().equals(drone.getStatus()))
                    || !active.getId().equals(drone.getCurrentTaskId())) {
                throw new BusinessException(ErrorCode.ORDER_EXCEPTION_NOT_ALLOWED, "无人机/任务状态异常，当前不可登记异常");
            }
            stage = "DELIVERING";
            recoverable = false;
            linkedTask = active;
            droneOld = drone.getStatus();
            droneNew = DroneStatus.RETURNING.name();
            droneEvent = "DRONE_RETURNING";
        } else {
            throw new BusinessException(ErrorCode.ORDER_EXCEPTION_NOT_ALLOWED,
                    "当前状态不可登记异常（仅待派单/未起飞已派单/配送中可登记）");
        }

        // 1) 订单 → EXCEPTION
        int orderRows = orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, orderStatus)
                .set(OrderEntity::getStatus, OrderStatus.EXCEPTION.name())
                .set(OrderEntity::getExceptionReason, text)
                .set(OrderEntity::getExceptionAt, now)
                .set(OrderEntity::getExceptionRecoverable, recoverable ? 1 : 0)
                .set(OrderEntity::getUpdatedAt, now));
        if (orderRows != 1) {
            throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT, "订单状态已变化，登记异常失败");
        }

        DeliveryException record = new DeliveryException();
        record.setOrderId(orderId);
        record.setStage(stage);
        record.setReason(text);
        record.setRecoverable(recoverable ? 1 : 0);
        record.setStatus("OPEN");
        record.setCreatedAt(now);
        record.setUpdatedAt(now);

        if (linkedTask == null) {
            // READY 阶段：仅订单变化，无关联任务/无人机
            record.setTaskId(null);
            record.setDroneId(null);
            exceptionMapper.insert(record);
            insertLog("ORDER", orderId, orderId, OrderStatus.READY.name(), OrderStatus.EXCEPTION.name(),
                    "ORDER_EXCEPTION", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
            cacheService.evictOrderAndDrone(orderId, null);
            return;
        }

        // 2) 任务 → EXCEPTION
        int taskRows = taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                .eq(DeliveryTask::getId, linkedTask.getId()).eq(DeliveryTask::getStatus, linkedTask.getStatus())
                .set(DeliveryTask::getStatus, TaskStatus.EXCEPTION.name())
                .set(DeliveryTask::getExceptionReason, text)
                .set(DeliveryTask::getUpdatedAt, now));
        if (taskRows != 1) {
            throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT, "任务状态已变化，登记异常失败");
        }

        // 3) 无人机：LOADING 立即释放为 STANDBY；空中阶段安全返航 RETURNING（保持绑定，关闭时回收）
        int droneRows;
        if (releaseDrone) {
            droneRows = droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                    .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, droneOld)
                    .eq(Drone::getCurrentTaskId, linkedTask.getId())
                    .set(Drone::getStatus, droneNew)
                    .set(Drone::getCurrentLoadGrams, 0)
                    .set(Drone::getCurrentTaskId, null)
                    .set(Drone::getUpdatedAt, now));
        } else {
            droneRows = droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                    .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, droneOld)
                    .eq(Drone::getCurrentTaskId, linkedTask.getId())
                    .set(Drone::getStatus, droneNew)
                    .set(Drone::getUpdatedAt, now));
        }
        if (droneRows != 1) {
            throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT, "无人机状态已变化，登记异常失败");
        }

        record.setTaskId(linkedTask.getId());
        record.setDroneId(drone.getId());
        exceptionMapper.insert(record);

        insertLog("ORDER", orderId, orderId, orderStatus, OrderStatus.EXCEPTION.name(),
                "ORDER_EXCEPTION", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
        insertLog("TASK", linkedTask.getId(), orderId, linkedTask.getStatus(), TaskStatus.EXCEPTION.name(),
                "TASK_EXCEPTION", adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
        insertLog("DRONE", drone.getId(), orderId, droneOld, droneNew,
                droneEvent, adminId, adminId == null ? "SYSTEM" : "ADMIN", text, now);
        cacheService.evictOrderAndDrone(orderId, drone.getId());
    }

    /**
     * 处理异常（G-09）：
     * CLOSE → 订单 CANCELLED（写退款编号）、异常 CLOSED、任务 CANCELLED、回收绑定/RETURNING 无人机；
     * REOPEN → 仅可恢复异常（无人机已释放）→ 订单 READY、异常 REOPENED、原任务 CANCELLED、清空异常字段。
     *
     * @param orderId  订单 id
     * @param decision CLOSE / REOPEN
     * @param remark   处理说明（可空）
     */
    @Transactional
    public void resolveException(Long orderId, String decision, String remark) {
        UserPrincipal admin = requireAdmin();
        String dec = decision == null ? "" : decision.trim();
        if (!"CLOSE".equals(dec) && !"REOPEN".equals(dec)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "decision 非法，仅支持 CLOSE/REOPEN");
        }
        String rem = remark == null ? null : remark.trim();
        if (rem != null && rem.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "处理说明最多 200 个字符");
        }
        OrderEntity order = requireOrder(orderId);
        DeliveryException ex = exceptionMapper.selectOne(new LambdaQueryWrapper<DeliveryException>()
                .eq(DeliveryException::getOrderId, orderId)
                .eq(DeliveryException::getStatus, "OPEN")
                .orderByDesc(DeliveryException::getId)
                .last("LIMIT 1"));
        if (ex == null) {
            throw new BusinessException(ErrorCode.NO_OPEN_EXCEPTION);
        }
        if (!OrderStatus.EXCEPTION.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.NO_OPEN_EXCEPTION, "订单当前不是异常状态，没有待处理异常");
        }
        Long adminId = admin.getUserId();
        LocalDateTime now = TimeUtil.now();
        DeliveryTask task = ex.getTaskId() == null ? null : taskMapper.selectById(ex.getTaskId());
        Drone drone = ex.getDroneId() == null ? null : droneMapper.selectById(ex.getDroneId());

        if ("REOPEN".equals(dec)) {
            boolean recoverable = ex.getRecoverable() != null && ex.getRecoverable() == 1
                    && order.getExceptionRecoverable() != null && order.getExceptionRecoverable() == 1;
            if (!recoverable) {
                throw new BusinessException(ErrorCode.EXCEPTION_NOT_RECOVERABLE);
            }
            if (task != null) {
                if (drone == null || !DroneStatus.STANDBY.name().equals(drone.getStatus())
                        || (drone.getCurrentTaskId() != null && drone.getCurrentTaskId().equals(task.getId()))) {
                    throw new BusinessException(ErrorCode.EXCEPTION_NOT_RECOVERABLE, "无人机尚未释放，暂不可恢复为待派单");
                }
                if (!TaskStatus.EXCEPTION.name().equals(task.getStatus())) {
                    throw new BusinessException(ErrorCode.EXCEPTION_NOT_RECOVERABLE, "原配送任务状态异常，暂不可恢复为待派单");
                }
            }
            if (orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                    .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.EXCEPTION.name())
                    .set(OrderEntity::getStatus, OrderStatus.READY.name())
                    .set(OrderEntity::getReadyAt, now)
                    .set(OrderEntity::getExceptionReason, null)
                    .set(OrderEntity::getExceptionRecoverable, 0)
                    .set(OrderEntity::getUpdatedAt, now)) != 1) {
                throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
            }
            if (exceptionMapper.update(null, new LambdaUpdateWrapper<DeliveryException>()
                    .eq(DeliveryException::getId, ex.getId()).eq(DeliveryException::getStatus, "OPEN")
                    .set(DeliveryException::getStatus, "REOPENED")
                    .set(DeliveryException::getResolution, rem == null || rem.isEmpty() ? "恢复为待派单" : rem)
                    .set(DeliveryException::getResolvedBy, adminId)
                    .set(DeliveryException::getResolvedAt, now)
                    .set(DeliveryException::getUpdatedAt, now)) != 1) {
                throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
            }
            if (task != null) {
                if (taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                        .eq(DeliveryTask::getId, task.getId()).eq(DeliveryTask::getStatus, TaskStatus.EXCEPTION.name())
                        .set(DeliveryTask::getStatus, TaskStatus.CANCELLED.name())
                        .set(DeliveryTask::getCancelledAt, now)
                        .set(DeliveryTask::getCancelReason, "异常恢复为待派单")
                        .set(DeliveryTask::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                insertLog("TASK", task.getId(), orderId, TaskStatus.EXCEPTION.name(), TaskStatus.CANCELLED.name(),
                        "TASK_CANCELLED", adminId, "ADMIN", "异常恢复为待派单，关闭原任务", now);
            }
            insertLog("ORDER", orderId, orderId, OrderStatus.EXCEPTION.name(), OrderStatus.READY.name(),
                    "ORDER_REOPENED", adminId, "ADMIN", rem == null || rem.isEmpty() ? "异常恢复为待派单" : rem, now);
            cacheService.evictOrderAndDrone(orderId, ex.getDroneId());
            return;
        }

        // CLOSE：订单 → CANCELLED、异常 → CLOSED、任务 → CANCELLED、按需回收无人机
        String baseReason = ex.getReason() == null ? "" : ex.getReason();
        String cancelReason = "异常关闭：" + (rem == null || rem.isEmpty() ? baseReason : rem);
        if (cancelReason.length() > 255) {
            cancelReason = cancelReason.substring(0, 255);
        }
        if (orderMapper.update(null, new LambdaUpdateWrapper<OrderEntity>()
                .eq(OrderEntity::getId, orderId).eq(OrderEntity::getStatus, OrderStatus.EXCEPTION.name())
                .set(OrderEntity::getStatus, OrderStatus.CANCELLED.name())
                .set(OrderEntity::getCancelReason, cancelReason)
                .set(OrderEntity::getCancelledAt, now)
                .set(OrderEntity::getRefundNo, newRefundNo(now))
                .set(OrderEntity::getExceptionRecoverable, 0)
                .set(OrderEntity::getUpdatedAt, now)) != 1) {
            throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
        }
        if (exceptionMapper.update(null, new LambdaUpdateWrapper<DeliveryException>()
                .eq(DeliveryException::getId, ex.getId()).eq(DeliveryException::getStatus, "OPEN")
                .set(DeliveryException::getStatus, "CLOSED")
                .set(DeliveryException::getResolution, rem == null || rem.isEmpty() ? "异常关闭并模拟退款" : rem)
                .set(DeliveryException::getResolvedBy, adminId)
                .set(DeliveryException::getResolvedAt, now)
                .set(DeliveryException::getUpdatedAt, now)) != 1) {
            throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
        }
        if (task != null && !TaskStatus.CANCELLED.name().equals(task.getStatus())
                && !TaskStatus.COMPLETED.name().equals(task.getStatus())) {
            String oldTaskStatus = task.getStatus();
            if (taskMapper.update(null, new LambdaUpdateWrapper<DeliveryTask>()
                    .eq(DeliveryTask::getId, task.getId()).eq(DeliveryTask::getStatus, oldTaskStatus)
                    .set(DeliveryTask::getStatus, TaskStatus.CANCELLED.name())
                    .set(DeliveryTask::getCancelledAt, now)
                    .set(DeliveryTask::getCancelReason, cancelReason)
                    .set(DeliveryTask::getUpdatedAt, now)) != 1) {
                throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
            }
            insertLog("TASK", task.getId(), orderId, oldTaskStatus, TaskStatus.CANCELLED.name(),
                    "TASK_CANCELLED", adminId, "ADMIN", cancelReason, now);
        }
        if (drone != null) {
            boolean bound = task != null && task.getId().equals(drone.getCurrentTaskId());
            boolean returning = DroneStatus.RETURNING.name().equals(drone.getStatus());
            if (bound || returning) {
                String oldDroneStatus = drone.getStatus();
                if (droneMapper.update(null, new LambdaUpdateWrapper<Drone>()
                        .eq(Drone::getId, drone.getId()).eq(Drone::getStatus, oldDroneStatus)
                        .set(Drone::getStatus, DroneStatus.STANDBY.name())
                        .set(Drone::getCurrentLoadGrams, 0)
                        .set(Drone::getCurrentTaskId, null)
                        .set(Drone::getUpdatedAt, now)) != 1) {
                    throw new BusinessException(ErrorCode.DELIVERY_STATE_CONFLICT);
                }
                insertLog("DRONE", drone.getId(), orderId, oldDroneStatus, DroneStatus.STANDBY.name(),
                        "DRONE_STANDBY", adminId, "ADMIN", "异常关闭，无人机回收待命", now);
            }
        }
        insertLog("ORDER", orderId, orderId, OrderStatus.EXCEPTION.name(), OrderStatus.CANCELLED.name(),
                "EXCEPTION_CLOSED", adminId, "ADMIN", cancelReason, now);
        cacheService.evictOrderAndDrone(orderId, ex.getDroneId());
    }

    // ==================== 内部辅助 ====================

    /**
     * 构造幂等派单结果：订单处于 ASSIGNED/DELIVERING/DELIVERED/COMPLETED 且存在任务时返回。
     *
     * @param order 订单
     * @return 幂等结果；不满足条件返回 null
     */
    private DispatchResultVO tryIdempotentResult(OrderEntity order) {
        if (order == null || !IDEMPOTENT_STATUSES.contains(order.getStatus())) {
            return null;
        }
        DeliveryTask task = latestTask(order.getId());
        if (task == null) {
            return null;
        }
        Drone drone = droneMapper.selectById(task.getDroneId());
        DispatchResultVO vo = new DispatchResultVO();
        vo.setSuccess(Boolean.TRUE);
        vo.setIdempotent(Boolean.TRUE);
        vo.setOrderId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setTaskId(task.getId());
        vo.setTaskNo(task.getTaskNo());
        if (drone != null) {
            vo.setDroneId(drone.getId());
            vo.setDroneCode(drone.getCode());
            vo.setDroneStatus(drone.getStatus());
            vo.setDroneBatteryPercent(NumUtil.round(drone.getBatteryPercent(), 2));
        }
        vo.setAssignedAt(order.getAssignedAt() != null ? order.getAssignedAt() : task.getCreatedAt());
        vo.setMessage("订单已派单，返回原任务结果");
        return vo;
    }

    /**
     * 构造无候选失败说明数据（DispatchFailureVO）。
     *
     * @param order        订单
     * @param candidateList 候选列表
     * @return 失败说明
     */
    private DispatchFailureVO buildFailure(OrderEntity order, CandidateListVO candidateList) {
        DispatchFailureVO vo = new DispatchFailureVO();
        vo.setSuccess(Boolean.FALSE);
        vo.setOrderId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setReason("无满足条件的无人机：请检查无人机是否待命、所属机巢是否启用、电量是否足够以及载重是否满足");
        vo.setEligibleCount(0);
        vo.setCandidates(candidateList.getCandidates());
        vo.setThresholds(candidateList.getThresholds());
        return vo;
    }

    /**
     * 构造 60004 错误明细：同时包含 candidate/reasons 与平铺的候选字段（顶层含 eligible=false）。
     *
     * @param order     订单
     * @param candidate 不合格候选
     * @return 错误明细 Map
     */
    private Map<String, Object> buildAssignFailureData(OrderEntity order, CandidateVO candidate) {
        Map<String, Object> data = objectMapper.convertValue(candidate,
                new TypeReference<LinkedHashMap<String, Object>>() { });
        data.put("success", Boolean.FALSE);
        data.put("orderId", order.getId());
        data.put("orderNo", order.getOrderNo());
        data.put("droneId", candidate.getDroneId());
        data.put("candidate", candidate);
        data.put("reasons", candidate.getReasons());
        return data;
    }

    /**
     * 按 seq 区间追加轨迹点（1 基闭区间）。标签：第 1 点机巢名、第 5 点取餐点名、第 11 点「收货点」。
     *
     * @param order      订单
     * @param task       任务
     * @param drone      无人机
     * @param route      完整 16 点路线
     * @param fromSeq    起始 seq（含）
     * @param toSeq      结束 seq（含）
     * @param now        记录时间
     * @param nestName   机巢名
     * @param pickupName 取餐点名
     */
    private void appendTrace(OrderEntity order, DeliveryTask task, Drone drone, List<TrackingVO.RoutePoint> route,
                             int fromSeq, int toSeq, LocalDateTime now, String nestName, String pickupName) {
        for (int seq = fromSeq; seq <= toSeq; seq++) {
            TrackingVO.RoutePoint point = route.get(seq - 1);
            TracePoint tp = new TracePoint();
            tp.setOrderId(order.getId());
            tp.setTaskId(task.getId());
            tp.setDroneId(drone.getId());
            tp.setSeq(seq);
            tp.setX(NumUtil.round(point.getX(), 2));
            tp.setY(NumUtil.round(point.getY(), 2));
            tp.setPointType(point.getKind());
            String label = null;
            if (seq == 1) {
                label = nestName;
            } else if (seq == 5) {
                label = pickupName;
            } else if (seq == 11) {
                label = "收货点";
            }
            tp.setLabel(label);
            tp.setRecordedAt(now);
            tracePointMapper.insert(tp);
        }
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
     * 构造推进不允许异常。
     *
     * @param event      事件
     * @param taskStatus 当前任务状态
     * @return 业务异常（80001）
     */
    private BusinessException advanceNotAllowed(String event, String taskStatus) {
        String expected = switch (event) {
            case "START_DELIVERY" -> TaskStatus.LOADING.name();
            case "BEGIN_LANDING" -> TaskStatus.DELIVERING.name();
            case "CONFIRM_DELIVERED" -> TaskStatus.LANDING.name();
            case "CONFIRM_RETURNED" -> TaskStatus.RETURNING.name();
            case "COMPLETE_CHARGING" -> TaskStatus.CHARGING.name();
            default -> "";
        };
        return new BusinessException(ErrorCode.TASK_ADVANCE_NOT_ALLOWED,
                "当前任务状态 " + taskStatus + " 不支持事件 " + event + "（需 " + expected + "）");
    }

    /**
     * 校验当前用户为管理员并返回。
     *
     * @return 管理员
     */
    private UserPrincipal requireAdmin() {
        UserPrincipal principal = UserContext.requireUser();
        if (!principal.isAdmin()) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
        }
        return principal;
    }

    /**
     * 校验当前用户为已通过审核的商家并返回。
     *
     * @return 商家用户
     */
    private UserPrincipal requireMerchant() {
        UserPrincipal principal = UserContext.requireUser();
        if (!principal.isMerchant()) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
        }
        if (principal.getMerchantId() == null || !"APPROVED".equals(principal.getMerchantStatus())) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_APPROVED);
        }
        return principal;
    }

    /**
     * 校验订单属于当前商家；越权 30001。
     *
     * @param order    订单
     * @param merchant 商家用户
     */
    private void requireOwnMerchant(OrderEntity order, UserPrincipal merchant) {
        if (merchant.getMerchantId() == null || !order.getMerchantId().equals(merchant.getMerchantId())) {
            throw new BusinessException(ErrorCode.DATA_FORBIDDEN, "无权操作其他商家的订单");
        }
    }

    /**
     * 读取订单，不存在 50000。
     *
     * @param orderId 订单 id
     * @return 订单实体
     */
    private OrderEntity requireOrder(Long orderId) {
        OrderEntity order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        return order;
    }

    /**
     * 查询订单最近任务（按 id 倒序）。
     *
     * @param orderId 订单 id
     * @return 最近任务或 null
     */
    private DeliveryTask latestTask(Long orderId) {
        return taskMapper.selectOne(new LambdaQueryWrapper<DeliveryTask>()
                .eq(DeliveryTask::getOrderId, orderId).orderByDesc(DeliveryTask::getId).last("LIMIT 1"));
    }

    /**
     * 查询订单当前活跃任务（LOADING/DELIVERING/LANDING/RETURNING/CHARGING，按 id 倒序）。
     *
     * @param orderId 订单 id
     * @return 活跃任务或 null
     */
    private DeliveryTask activeTask(Long orderId) {
        return taskMapper.selectOne(new LambdaQueryWrapper<DeliveryTask>()
                .eq(DeliveryTask::getOrderId, orderId)
                .in(DeliveryTask::getStatus, TaskStatus.ACTIVE_STATUSES)
                .orderByDesc(DeliveryTask::getId).last("LIMIT 1"));
    }

    /**
     * 生成唯一任务号：DT + yyyyMMddHHmmss + 4 位随机数字。
     *
     * @param now 当前时间
     * @return 唯一任务号
     */
    private String newTaskNo(LocalDateTime now) {
        for (int i = 0; i < 20; i++) {
            String candidate = "DT" + now.format(STAMP) + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            if (taskMapper.selectCount(new LambdaQueryWrapper<DeliveryTask>().eq(DeliveryTask::getTaskNo, candidate)) == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ErrorCode.DATA_CONFLICT, "任务号生成冲突，请重试");
    }

    /**
     * 生成模拟退款编号：REFUND- + yyyyMMddHHmmss + 4 位随机数字。
     *
     * @param now 当前时间
     * @return 退款编号
     */
    private String newRefundNo(LocalDateTime now) {
        return "REFUND-" + now.format(STAMP) + "-" + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }
}
