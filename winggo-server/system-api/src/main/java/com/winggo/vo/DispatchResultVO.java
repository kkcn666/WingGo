package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 派单成功结果 VO（G-05 / G-06；含幂等重放结果）。
 */
@Data
public class DispatchResultVO {

    /** 固定为 true。 */
    private Boolean success = Boolean.TRUE;

    /** 是否为重复派单的幂等结果。 */
    private Boolean idempotent;

    /** 订单 id。 */
    private Long orderId;

    /** 订单号。 */
    private String orderNo;

    /** 任务 id。 */
    private Long taskId;

    /** 任务号。 */
    private String taskNo;

    /** 无人机 id。 */
    private Long droneId;

    /** 无人机编号。 */
    private String droneCode;

    /** 无人机当前状态。 */
    private String droneStatus;

    /** 无人机当前电量。 */
    private BigDecimal droneBatteryPercent;

    /** 派单时间。 */
    private LocalDateTime assignedAt;

    /** 结果说明。 */
    private String message;
}
