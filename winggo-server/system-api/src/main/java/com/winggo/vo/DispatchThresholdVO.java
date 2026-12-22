package com.winggo.vo;

import java.math.BigDecimal;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 派单判定阈值 VO（来自 winggo.dispatch.* 配置）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DispatchThresholdVO {

    /** 每 100 归一化坐标单位耗电 %。 */
    private BigDecimal energyPer100Units;

    /** 固定起飞耗电 %。 */
    private BigDecimal takeoffEnergyPercent;

    /** 固定降落耗电 %。 */
    private BigDecimal landingEnergyPercent;

    /** 安全余量 %。 */
    private BigDecimal safetyMarginPercent;

    /** 充电目标电量 %。 */
    private BigDecimal chargingTargetPercent;
}
