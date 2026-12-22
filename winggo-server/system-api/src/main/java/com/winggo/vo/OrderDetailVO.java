package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 订单详情 VO = 订单摘要全部字段 + 明细、时间线、评价、无人机/任务快照与可用操作。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OrderDetailVO extends OrderSummaryVO {

    /** 消费者备注。 */
    private String remark;

    /** 模拟支付状态。 */
    private String payStatus;

    /** 模拟支付流水号。 */
    private String paymentNo;

    /** 模拟支付时间。 */
    private LocalDateTime paidAt;

    /** 模拟退款编号。 */
    private String refundNo;

    /** 取消/拒单/异常关闭原因。 */
    private String cancelReason;

    /** 当前异常原因。 */
    private String exceptionReason;

    /** 异常是否可恢复待派。 */
    private Boolean exceptionRecoverable;

    /** 收货电话快照。 */
    private String receiverPhone;

    /** 收货点坐标 x。 */
    private BigDecimal receiverX;

    /** 收货点坐标 y。 */
    private BigDecimal receiverY;

    /** 取餐点名/店铺名快照。 */
    private String pickupName;

    /** 取餐地址快照。 */
    private String pickupAddress;

    /** 取餐点坐标 x。 */
    private BigDecimal pickupX;

    /** 取餐点坐标 y。 */
    private BigDecimal pickupY;

    /** 订单明细。 */
    private List<OrderItemVO> items = new ArrayList<>();

    /** 评价（未评价为 null）。 */
    private ReviewVO review;

    /** 时间线。 */
    private List<TimelineItemVO> timeline = new ArrayList<>();

    /** 关联无人机信息（无任务为 null）。 */
    private OrderDroneVO drone;

    /** 最近任务信息（无任务为 null）。 */
    private OrderTaskVO task;

    /** 当前登录人可用操作。 */
    private OrderActionsVO availableActions = new OrderActionsVO();
}
