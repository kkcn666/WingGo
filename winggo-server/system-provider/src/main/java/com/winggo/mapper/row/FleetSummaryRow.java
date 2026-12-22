package com.winggo.mapper.row;

import java.math.BigDecimal;

import lombok.Data;

/**
 * 机队汇总聚合行（按全部无人机统计）。
 */
@Data
public class FleetSummaryRow {

    /** 无人机总数。 */
    private Long totalDrones;

    /** 待命数量。 */
    private Long standbyCount;

    /** 平均电量（原始值，Java 侧保留 1 位）。 */
    private BigDecimal averageBattery;

    /** 低电量（<30%）数量。 */
    private Long lowBatteryCount;
}
