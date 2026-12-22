package com.winggo.controller.customer;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.PageResult;
import com.winggo.common.Result;
import com.winggo.dto.OrderDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.DeliveryFlowService;
import com.winggo.service.OrderService;
import com.winggo.service.ReviewService;
import com.winggo.vo.OrderDetailVO;
import com.winggo.vo.OrderSummaryVO;
import com.winggo.vo.ReviewVO;
import com.winggo.vo.TrackingVO;

import lombok.RequiredArgsConstructor;

/**
 * 消费者订单、追踪、确认收货与评价接口（E-01 ~ E-07）。
 *
 * <p>下单/列表/确认收货/评价仅 CUSTOMER；详情、追踪按归属（本人/本店/ADMIN）鉴权；取消允许
 * 消费者本人或 ADMIN（服务层校验）。</p>
 */
@RestController
@RequestMapping("/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final DeliveryFlowService deliveryFlowService;
    private final ReviewService reviewService;

    /**
     * 下单（E-01）：服务端重算金额并保存快照，模拟支付成功，初始 WAIT_ACCEPT。
     *
     * @param request 下单请求
     * @return 订单详情
     */
    @RequireRole("CUSTOMER")
    @PostMapping
    public Result<OrderDetailVO> create(@RequestBody OrderDtos.OrderCreateRequest request) {
        return Result.success(orderService.createOrder(request));
    }

    /**
     * 我的订单分页（E-02）。
     *
     * @param page        页码
     * @param size        每页条数
     * @param status      精确状态（优先）
     * @param statusGroup 状态分组 ACTIVE/COMPLETED/CLOSED
     * @return 分页订单摘要
     */
    @RequireRole("CUSTOMER")
    @GetMapping
    public Result<PageResult<OrderSummaryVO>> list(@RequestParam(value = "page", required = false) Integer page,
                                                   @RequestParam(value = "size", required = false) Integer size,
                                                   @RequestParam(value = "status", required = false) String status,
                                                   @RequestParam(value = "statusGroup", required = false) String statusGroup) {
        return Result.success(orderService.listCustomerOrders(page, size, status, statusGroup));
    }

    /**
     * 订单详情（E-03，按归属：本人/本店/ADMIN）。
     *
     * @param id 订单 id
     * @return 订单详情
     */
    @GetMapping("/{id}")
    public Result<OrderDetailVO> detail(@PathVariable("id") Long id) {
        return Result.success(orderService.getOrderDetail(id));
    }

    /**
     * 订单追踪（E-04，按归属；始终读库）。
     *
     * @param id 订单 id
     * @return 追踪 VO
     */
    @GetMapping("/{id}/tracking")
    public Result<TrackingVO> tracking(@PathVariable("id") Long id) {
        return Result.success(orderService.getTracking(id));
    }

    /**
     * 取消订单（E-05）：消费者本人或管理员；规则与释放无人机见状态机。
     *
     * @param id      订单 id
     * @param request 取消请求（可空，reason 可空）
     * @return 取消后的订单详情
     */
    @PostMapping("/{id}/cancel")
    public Result<OrderDetailVO> cancel(@PathVariable("id") Long id,
                                        @RequestBody(required = false) OrderDtos.CancelRequest request) {
        deliveryFlowService.cancelOrder(id, request == null ? null : request.getReason());
        return Result.success(orderService.getOrderDetail(id));
    }

    /**
     * 确认收货（E-06）：仅消费者本人 DELIVERED → COMPLETED。
     *
     * @param id 订单 id
     * @return 确认后的订单详情
     */
    @RequireRole("CUSTOMER")
    @PostMapping("/{id}/confirm")
    public Result<OrderDetailVO> confirm(@PathVariable("id") Long id) {
        deliveryFlowService.confirmReceipt(id);
        return Result.success(orderService.getOrderDetail(id));
    }

    /**
     * 评价订单（E-07）：仅本人 COMPLETED 订单且仅一次。
     *
     * @param id      订单 id
     * @param request 评价请求
     * @return 评价 VO
     */
    @RequireRole("CUSTOMER")
    @PostMapping("/{id}/review")
    public Result<ReviewVO> review(@PathVariable("id") Long id,
                                   @RequestBody OrderDtos.ReviewRequest request) {
        return Result.success(reviewService.createReview(id, request));
    }
}
