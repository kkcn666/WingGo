package com.winggo.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 订单、评价、派单、配送推进与异常处理请求 DTO。
 */
public final class OrderDtos {

    private OrderDtos() {
    }

    /**
     * 下单请求（E-01）。
     */
    @Data
    public static class OrderCreateRequest {

        /** 商品明细：dishId + quantity（1–99）。 */
        private List<OrderItemRequest> items;

        /** 收货地址 id（必须属于当前用户）。 */
        private Long addressId;

        /** 备注（≤200 字，可空）。 */
        private String remark;

        /** 客户端幂等请求号（≤64 字，可空）。 */
        private String requestId;
    }

    /**
     * 下单商品项。
     */
    @Data
    public static class OrderItemRequest {

        /** 菜品 id。 */
        private Long dishId;

        /** 数量（1–99）。 */
        private Integer quantity;
    }

    /**
     * 商家拒单请求（F-04）：reason 必填 1–200 字（业务层校验并返回 10001）。
     */
    @Data
    public static class RejectRequest {

        /** 拒单原因（必填）。 */
        private String reason;
    }

    /**
     * 取消订单请求（E-05，reason 可空）。
     */
    @Data
    public static class CancelRequest {

        /** 取消原因（≤200 字，可空）。 */
        private String reason;
    }

    /**
     * 评价请求（E-07）。
     */
    @Data
    public static class ReviewRequest {

        /** 评分 1–5（非法时业务层返回 90002）。 */
        private Integer rating;

        /** 文字评价（≤500 字，可空）。 */
        private String content;

        /** 标签（最多 5 个、每个 ≤20 字）。 */
        private List<String> tags;
    }

    /**
     * 配送推进请求（G-07）。
     */
    @Data
    public static class AdvanceRequest {

        /** 事件：START_DELIVERY / BEGIN_LANDING / CONFIRM_DELIVERED / CONFIRM_RETURNED / COMPLETE_CHARGING。 */
        @NotBlank(message = "event 不能为空")
        private String event;

        /** 备注（≤200 字，可空）。 */
        private String remark;
    }

    /**
     * 登记异常请求（G-08）。
     */
    @Data
    public static class ExceptionRequest {

        /** 异常原因（1–200 字）。 */
        @NotBlank(message = "异常原因不能为空")
        @Size(max = 200, message = "异常原因最多 200 个字符")
        private String reason;
    }

    /**
     * 异常处理请求（G-09）。
     */
    @Data
    public static class ExceptionResolveRequest {

        /** 处理决定：CLOSE / REOPEN。 */
        @NotBlank(message = "decision 不能为空")
        private String decision;

        /** 处理说明（≤200 字，可空）。 */
        private String remark;
    }

    /**
     * 人工选择无人机派单请求（G-06）。
     */
    @Data
    public static class DispatchAssignRequest {

        /** 目标无人机 id。 */
        @NotNull(message = "droneId 不能为空")
        private Long droneId;
    }
}
