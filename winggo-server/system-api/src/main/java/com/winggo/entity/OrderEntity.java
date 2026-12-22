package com.winggo.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 订单主表实体（orders）：金额、地址、取餐点与状态时间戳均落库。
 */
@Data
@TableName("orders")
public class OrderEntity {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号（唯一）。 */
    private String orderNo;

    /** 消费者用户 id。 */
    private Long customerId;

    /** 商家 id。 */
    private Long merchantId;

    /** 客户端幂等请求号（同一消费者唯一，可空）。 */
    private String requestId;

    /** 收货人快照。 */
    private String receiverName;

    /** 收货电话快照。 */
    private String receiverPhone;

    /** 收货地址快照。 */
    private String receiverAddress;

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

    /** 商品金额（服务端重算）。 */
    private BigDecimal productAmount;

    /** 配送费（演示为 0）。 */
    private BigDecimal deliveryFee;

    /** 订单总额 = 商品金额 + 配送费。 */
    private BigDecimal totalAmount;

    /** 订单总重量（g）。 */
    private Integer totalWeightGrams;

    /** 消费者备注。 */
    private String remark;

    /** 订单状态。 */
    private String status;

    /** 模拟支付状态：SIMULATED_PAID。 */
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

    /** 异常是否可恢复待派：1 可，0 不可。 */
    private Integer exceptionRecoverable;

    /** 商家接单时间。 */
    private LocalDateTime acceptedAt;

    /** 商家出餐时间。 */
    private LocalDateTime readyAt;

    /** 派单成功时间。 */
    private LocalDateTime assignedAt;

    /** 起飞/开始配送时间。 */
    private LocalDateTime deliveringAt;

    /** 送达时间。 */
    private LocalDateTime deliveredAt;

    /** 用户确认完成时间。 */
    private LocalDateTime completedAt;

    /** 取消/拒单/异常关闭时间。 */
    private LocalDateTime cancelledAt;

    /** 异常登记时间。 */
    private LocalDateTime exceptionAt;

    /** 下单时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
