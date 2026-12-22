package com.winggo.vo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 派单候选无人机判定 VO（逐机解释硬条件与耗电估算）。
 */
@Data
public class CandidateVO {

    /** 无人机 id。 */
    private Long droneId;

    /** 无人机编号。 */
    private String droneCode;

    /** 型号。 */
    private String model;

    /** 所属机巢 id。 */
    private Long nestId;

    /** 所属机巢名称。 */
    private String nestName;

    /** 机巢状态。 */
    private String nestStatus;

    /** 无人机状态。 */
    private String status;

    /** 无人机状态中文标签。 */
    private String statusLabel;

    /** 当前电量。 */
    private BigDecimal batteryPercent;

    /** 最大载重（g）。 */
    private Integer maxPayloadGrams;

    /** 当前载重（g）。 */
    private Integer currentLoadGrams;

    /** 剩余载重（g）。 */
    private Integer remainingPayloadGrams;

    /** 订单重量（g）。 */
    private Integer orderWeightGrams;

    /** 机巢到取餐点距离（2 位小数）。 */
    private BigDecimal distanceToPickup;

    /** 去程总距离（机巢→取餐点→收货点，2 位小数）。 */
    private BigDecimal outboundDistance;

    /** 返航距离（收货点→机巢，2 位小数）。 */
    private BigDecimal returnDistance;

    /** 预计去程耗电（1 位小数）。 */
    private BigDecimal estimatedOutboundEnergy;

    /** 预计返航耗电（1 位小数）。 */
    private BigDecimal estimatedReturnEnergy;

    /** 本次任务所需电量（去程+返航+安全余量，1 位小数）。 */
    private BigDecimal requiredEnergy;

    /** 电量是否足够。 */
    private Boolean energyEnough;

    /** 载重是否足够。 */
    private Boolean payloadEnough;

    /** 机巢是否启用。 */
    private Boolean nestAvailable;

    /** 无人机是否待命。 */
    private Boolean statusReady;

    /** 是否满足全部硬条件。 */
    private Boolean eligible;

    /** 不可派原因（eligible=true 时为空数组）。 */
    private List<String> reasons = new ArrayList<>();

    /** 推荐排名（仅 eligible 从 1 递增；否则 null）。 */
    private Integer rank;
}
