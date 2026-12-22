package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 无人机 VO（档案 + 运行态 + 当前订单/任务）。
 */
@Data
public class DroneVO {

    /** 无人机 id。 */
    private Long id;

    /** 无人机编号。 */
    private String code;

    /** 型号。 */
    private String model;

    /** 所属机巢 id。 */
    private Long nestId;

    /** 所属机巢名称。 */
    private String nestName;

    /** 当前运行状态。 */
    private String status;

    /** 状态中文标签。 */
    private String statusLabel;

    /** 当前电量（0–100）。 */
    private BigDecimal batteryPercent;

    /** 最大载重（g）。 */
    private Integer maxPayloadGrams;

    /** 当前载重（g）。 */
    private Integer currentLoadGrams;

    /** 剩余载重（g）。 */
    private Integer remainingPayloadGrams;

    /** 额定续航（分钟，档案）。 */
    private Integer ratedEnduranceMinutes;

    /** 额定耗电参数（档案展示）。 */
    private BigDecimal energyPer100Units;

    /** 当前活跃任务 id（无则为 null）。 */
    private Long currentTaskId;

    /** 当前任务对应订单 id（无则为 null）。 */
    private Long currentOrderId;

    /** 当前任务对应订单号（无则为 null）。 */
    private String currentOrderNo;

    /** 当前任务状态（无则为 null）。 */
    private String currentTaskStatus;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
