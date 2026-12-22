package com.winggo.controller.admin;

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
import com.winggo.vo.OrderDetailVO;
import com.winggo.vo.OrderSummaryVO;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 管理员订单总览、配送推进与异常处理接口（G-01、G-07、G-08、G-09）。
 */
@RestController
@RequestMapping("/v1/admin/orders")
@RequireRole("ADMIN")
@RequiredArgsConstructor
public class AdminOrderController {

    private final OrderService orderService;
    private final DeliveryFlowService deliveryFlowService;

    /**
     * 订单总览（G-01）：关键字/状态/分组/商家/日期筛选。
     *
     * @param page        页码
     * @param size        每页条数
     * @param keyword     订单号关键字
     * @param status      精确状态（优先）
     * @param statusGroup 状态分组（支持 DISPATCH_ACTIVE）
     * @param merchantId  商家 id
     * @param dateFrom    起始日期 yyyy-MM-dd（含）
     * @param dateTo      结束日期 yyyy-MM-dd（含）
     * @return 分页订单摘要
     */
    @GetMapping
    public Result<PageResult<OrderSummaryVO>> list(@RequestParam(value = "page", required = false) Integer page,
                                                   @RequestParam(value = "size", required = false) Integer size,
                                                   @RequestParam(value = "keyword", required = false) String keyword,
                                                   @RequestParam(value = "status", required = false) String status,
                                                   @RequestParam(value = "statusGroup", required = false) String statusGroup,
                                                   @RequestParam(value = "merchantId", required = false) Long merchantId,
                                                   @RequestParam(value = "dateFrom", required = false) String dateFrom,
                                                   @RequestParam(value = "dateTo", required = false) String dateTo) {
        return Result.success(orderService.listAdminOrders(page, size, keyword, status, statusGroup,
                merchantId, dateFrom, dateTo));
    }

    /**
     * 手动推进配送状态（G-07）。
     *
     * @param orderId 订单 id
     * @param request 推进请求
     * @return 推进后的订单详情
     */
    @PostMapping("/{orderId}/delivery/advance")
    public Result<OrderDetailVO> advance(@PathVariable("orderId") Long orderId,
                                         @Valid @RequestBody OrderDtos.AdvanceRequest request) {
        deliveryFlowService.advance(orderId, request.getEvent(), request.getRemark());
        return Result.success(orderService.getOrderDetail(orderId));
    }

    /**
     * 登记配送异常（G-08）。
     *
     * @param orderId 订单 id
     * @param request 异常请求
     * @return 登记后的订单详情
     */
    @PostMapping("/{orderId}/exception")
    public Result<OrderDetailVO> exception(@PathVariable("orderId") Long orderId,
                                           @Valid @RequestBody OrderDtos.ExceptionRequest request) {
        deliveryFlowService.registerException(orderId, request.getReason());
        return Result.success(orderService.getOrderDetail(orderId));
    }

    /**
     * 处理异常（G-09）：CLOSE 取消关闭 / REOPEN 恢复待派。
     *
     * @param orderId 订单 id
     * @param request 处理请求
     * @return 处理后的订单详情
     */
    @PostMapping("/{orderId}/exception/resolve")
    public Result<OrderDetailVO> resolveException(@PathVariable("orderId") Long orderId,
                                                  @Valid @RequestBody OrderDtos.ExceptionResolveRequest request) {
        deliveryFlowService.resolveException(orderId, request.getDecision(), request.getRemark());
        return Result.success(orderService.getOrderDetail(orderId));
    }
}
