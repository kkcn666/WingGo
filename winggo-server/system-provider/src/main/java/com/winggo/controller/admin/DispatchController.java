package com.winggo.controller.admin;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.dto.OrderDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.DeliveryFlowService;
import com.winggo.service.OrderService;
import com.winggo.vo.CandidateListVO;
import com.winggo.vo.DispatchResultVO;
import com.winggo.vo.OrderSummaryVO;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 调度中心派单接口（G-02 ~ G-06，仅 ADMIN）。
 */
@RestController
@RequestMapping("/v1/admin/dispatch")
@RequireRole("ADMIN")
@RequiredArgsConstructor
public class DispatchController {

    private final OrderService orderService;
    private final DeliveryFlowService deliveryFlowService;

    /**
     * 待派队列（G-02）：READY，按 readyAt 升序，最多 100 条。
     *
     * @return 待派订单摘要
     */
    @GetMapping("/pending")
    public Result<List<OrderSummaryVO>> pending() {
        return Result.success(orderService.dispatchPending());
    }

    /**
     * 进行中队列（G-03）：ASSIGNED/DELIVERING/DELIVERED 且存在活跃任务，按 assignedAt 升序。
     *
     * @return 进行中订单摘要
     */
    @GetMapping("/active")
    public Result<List<OrderSummaryVO>> active() {
        return Result.success(orderService.dispatchActive());
    }

    /**
     * 订单候选无人机列表（G-04）：仅 READY，否则 60001。
     *
     * @param orderId 订单 id
     * @return 候选列表
     */
    @GetMapping("/orders/{orderId}/candidates")
    public Result<CandidateListVO> candidates(@PathVariable("orderId") Long orderId) {
        return Result.success(deliveryFlowService.candidates(orderId));
    }

    /**
     * 自动派单（G-05）：无候选 409/60000（data=DispatchFailureVO）；已派返回幂等结果。
     *
     * @param orderId 订单 id
     * @return 派单结果
     */
    @PostMapping("/orders/{orderId}/auto")
    public Result<DispatchResultVO> auto(@PathVariable("orderId") Long orderId) {
        return Result.success(deliveryFlowService.autoDispatch(orderId));
    }

    /**
     * 人工选择无人机派单（G-06）：仅 eligible 无人机；不满足 409/60004。
     *
     * @param orderId 订单 id
     * @param request 选机请求
     * @return 派单结果
     */
    @PostMapping("/orders/{orderId}/assign")
    public Result<DispatchResultVO> assign(@PathVariable("orderId") Long orderId,
                                           @Valid @RequestBody OrderDtos.DispatchAssignRequest request) {
        return Result.success(deliveryFlowService.assignDispatch(orderId, request.getDroneId()));
    }
}
