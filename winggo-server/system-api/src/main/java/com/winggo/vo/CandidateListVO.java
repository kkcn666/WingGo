package com.winggo.vo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 派单候选列表 VO（G-04）。
 */
@Data
public class CandidateListVO {

    /** 订单 id。 */
    private Long orderId;

    /** 订单号。 */
    private String orderNo;

    /** 订单重量（g）。 */
    private Integer orderWeightGrams;

    /** 取餐点 x。 */
    private BigDecimal pickupX;

    /** 取餐点 y。 */
    private BigDecimal pickupY;

    /** 收货点 x。 */
    private BigDecimal receiverX;

    /** 收货点 y。 */
    private BigDecimal receiverY;

    /** 满足条件的候选数量。 */
    private Integer eligibleCount;

    /** 全部候选无人机判定（eligible 在前按排名，ineligible 按 id 升序在后）。 */
    private List<CandidateVO> candidates = new ArrayList<>();

    /** 派单判定阈值。 */
    private DispatchThresholdVO thresholds;
}
