package com.winggo.mapper.row;

import lombok.Data;

/**
 * 近 7 日订单趋势聚合行。
 */
@Data
public class TrendRow {

    /** 日期 yyyy-MM-dd。 */
    private String dt;

    /** 当日新建订单数。 */
    private Long orderCount;

    /** 当日新建订单中当前状态为 COMPLETED 的数量。 */
    private Long completedCount;
}
