package com.winggo.vo;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 派单失败/无候选说明 VO（作为 409/60000 的 data 返回）。
 */
@Data
public class DispatchFailureVO {

    /** 固定为 false。 */
    private Boolean success = Boolean.FALSE;

    /** 订单 id。 */
    private Long orderId;

    /** 订单号。 */
    private String orderNo;

    /** 失败原因说明。 */
    private String reason;

    /** 满足条件的候选数量（无候选时恒为 0）。 */
    private Integer eligibleCount = 0;

    /** 全部候选判定（含逐机原因）。 */
    private List<CandidateVO> candidates = new ArrayList<>();

    /** 派单判定阈值。 */
    private DispatchThresholdVO thresholds;
}
