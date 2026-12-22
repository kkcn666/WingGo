package com.winggo.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 配送异常记录实体（delivery_exception）：OPEN → CLOSED / REOPENED。
 */
@Data
@TableName("delivery_exception")
public class DeliveryException {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单 id。 */
    private Long orderId;

    /** 关联配送任务 id（无任务可空）。 */
    private Long taskId;

    /** 关联无人机 id（可空）。 */
    private Long droneId;

    /** 登记时订单原状态：READY / ASSIGNED / DELIVERING。 */
    private String stage;

    /** 异常原因。 */
    private String reason;

    /** 是否可恢复为待派单：1 是，0 否。 */
    private Integer recoverable;

    /** 处理状态：OPEN / CLOSED / REOPENED。 */
    private String status;

    /** 处理说明。 */
    private String resolution;

    /** 处理管理员 id。 */
    private Long resolvedBy;

    /** 处理时间。 */
    private LocalDateTime resolvedAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
