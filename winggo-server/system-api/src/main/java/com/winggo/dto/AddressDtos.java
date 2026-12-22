package com.winggo.dto;

import java.math.BigDecimal;

import lombok.Data;

/**
 * 消费者地址请求 DTO（新增与修改共用；修改时字段可部分缺省，仅校验并更新非空字段）。
 */
public final class AddressDtos {

    private AddressDtos() {
    }

    /**
     * 地址新增/修改请求。
     */
    @Data
    public static class AddressRequest {

        /** 收货人。 */
        private String receiverName;

        /** 收货电话。 */
        private String phone;

        /** 收货地址描述。 */
        private String addressDetail;

        /** 归一化 x（0–1000）。 */
        private BigDecimal x;

        /** 归一化 y（0–1000）。 */
        private BigDecimal y;

        /** 是否默认地址（true/false 或 1/0 均可）。 */
        private Boolean isDefault;
    }
}
