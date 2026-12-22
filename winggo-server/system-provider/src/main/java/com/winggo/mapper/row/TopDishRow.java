package com.winggo.mapper.row;

import java.math.BigDecimal;

import lombok.Data;

/**
 * 菜品销量 Top 聚合行（仅有效订单明细）。
 */
@Data
public class TopDishRow {

    /** 菜品 id。 */
    private Long dishId;

    /** 菜品名称（取明细快照名）。 */
    private String dishName;

    /** 有效销量（数量合计）。 */
    private Long quantity;

    /** 金额合计（小计之和）。 */
    private BigDecimal amount;
}
