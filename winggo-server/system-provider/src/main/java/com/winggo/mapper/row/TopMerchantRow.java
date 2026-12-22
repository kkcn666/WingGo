package com.winggo.mapper.row;

import java.math.BigDecimal;

import lombok.Data;

/**
 * 商家订单 Top 聚合行（仅有效订单）。
 */
@Data
public class TopMerchantRow {

    /** 商家 id。 */
    private Long merchantId;

    /** 店铺名。 */
    private String shopName;

    /** 有效订单数。 */
    private Long orderCount;

    /** 有效订单金额合计。 */
    private BigDecimal amount;
}
