package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 订单列表/摘要 VO。
 */
@Data
public class OrderSummaryVO {

    /** 订单 id。 */
    private Long id;

    /** 订单号。 */
    private String orderNo;

    /** 消费者用户 id。 */
    private Long customerId;

    /** 消费者昵称。 */
    private String customerNickname;

    /** 商家 id。 */
    private Long merchantId;

    /** 商家名称。 */
    private String merchantName;

    /** 订单总额（元）。 */
    private BigDecimal totalAmount;

    /** 商品金额（元）。 */
    private BigDecimal productAmount;

    /** 配送费（元，演示为 0）。 */
    private BigDecimal deliveryFee;

    /** 订单总重量（g）。 */
    private Integer totalWeightGrams;

    /** 状态编码。 */
    private String status;

    /** 状态中文标签。 */
    private String statusLabel;

    /** 商品件数（数量合计）。 */
    private Integer itemCount;

    /** 封面图（第一件菜品图）。 */
    private String coverImage;

    /** 商品摘要，如「香煎鸡胸能量碗 ×1 等 2 件」。 */
    private String itemSummary;

    /** 收货地址快照。 */
    private String receiverAddress;

    /** 收货人快照。 */
    private String receiverName;

    /** 下单时间。 */
    private LocalDateTime createdAt;

    /** 接单时间。 */
    private LocalDateTime acceptedAt;

    /** 出餐时间。 */
    private LocalDateTime readyAt;

    /** 派单时间。 */
    private LocalDateTime assignedAt;

    /** 起飞/开始配送时间。 */
    private LocalDateTime deliveringAt;

    /** 送达时间。 */
    private LocalDateTime deliveredAt;

    /** 完成时间。 */
    private LocalDateTime completedAt;

    /** 取消时间。 */
    private LocalDateTime cancelledAt;

    /** 异常登记时间。 */
    private LocalDateTime exceptionAt;

    /** 是否已评价。 */
    private Boolean reviewed;

    /** 关联无人机 id（无任务为 null）。 */
    private Long droneId;

    /** 关联无人机编号（无任务为 null）。 */
    private String droneCode;

    /** 无人机当前状态（无任务为 null）。 */
    private String droneStatus;

    /** 最近任务 id（无任务为 null）。 */
    private Long taskId;

    /** 最近任务状态（无任务为 null）。 */
    private String taskStatus;
}
