package com.winggo.vo;

import java.math.BigDecimal;

import lombok.Data;

/**
 * 订单明细 VO（下单时快照）。
 */
@Data
public class OrderItemVO {

    /** 明细 id。 */
    private Long id;

    /** 菜品 id。 */
    private Long dishId;

    /** 菜品名称快照。 */
    private String dishName;

    /** 菜品图片快照。 */
    private String dishImage;

    /** 下单单价快照。 */
    private BigDecimal unitPrice;

    /** 数量。 */
    private Integer quantity;

    /** 单份重量快照（g）。 */
    private Integer weightGrams;

    /** 小计。 */
    private BigDecimal subtotal;
}
