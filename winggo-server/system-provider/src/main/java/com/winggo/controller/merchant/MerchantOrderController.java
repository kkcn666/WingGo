package com.winggo.controller.merchant;

import java.util.Map;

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

import lombok.RequiredArgsConstructor;

/**
 * 商家订单工作台接口（F-01 ~ F-05，仅已通过审核商家且仅本店）。
 */
@RestController
@RequestMapping("/v1/merchant/orders")
@RequireRole("MERCHANT")
@RequiredArgsConstructor
public class MerchantOrderController {

    private final OrderService orderService;
    private final DeliveryFlowService deliveryFlowService;

    /**
     * 本店订单分页（F-01）。
     *
     * @param page        页码
     * @param size        每页条数
     * @param status      精确状态（优先）
     * @param statusGroup 状态分组
     * @param keyword     订单号关键字
     * @return 分页订单摘要
     */
    @GetMapping
    public Result<PageResult<OrderSummaryVO>> list(@RequestParam(value = "page", required = false) Integer page,
                                                   @RequestParam(value = "size", required = false) Integer size,
                                                   @RequestParam(value = "status", required = false) String status,
                                                   @RequestParam(value = "statusGroup", required = false) String statusGroup,
                                                   @RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(orderService.listMerchantOrders(page, size, status, statusGroup, keyword));
    }

    /**
     * 本店订单各状态数量与总数（F-02）。
     *
     * @return 状态计数
     */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        return Result.success(orderService.merchantOrderStats());
    }

    /**
     * 接单（F-03）：仅本店 WAIT_ACCEPT → ACCEPTED。
     *
     * @param id 订单 id
     * @return 接单后的订单详情
     */
    @PostMapping("/{id}/accept")
    public Result<OrderDetailVO> accept(@PathVariable("id") Long id) {
        deliveryFlowService.acceptOrder(id);
        return Result.success(orderService.getOrderDetail(id));
    }

    /**
     * 拒单（F-04）：仅本店 WAIT_ACCEPT → CANCELLED；reason 必填 1–200 字。
     *
     * @param id      订单 id
     * @param request 拒单请求
     * @return 拒单后的订单详情
     */
    @PostMapping("/{id}/reject")
    public Result<OrderDetailVO> reject(@PathVariable("id") Long id,
                                        @RequestBody(required = false) OrderDtos.RejectRequest request) {
        deliveryFlowService.rejectOrder(id, request == null ? null : request.getReason());
        return Result.success(orderService.getOrderDetail(id));
    }

    /**
     * 上报出餐（F-05）：仅本店 ACCEPTED → READY。
     *
     * @param id 订单 id
     * @return 出餐后的订单详情
     */
    @PostMapping("/{id}/ready")
    public Result<OrderDetailVO> ready(@PathVariable("id") Long id) {
        deliveryFlowService.readyOrder(id);
        return Result.success(orderService.getOrderDetail(id));
    }
}
