package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 消费者收货地址 VO。
 */
@Data
public class AddressVO {

    /** 地址 id。 */
    private Long id;

    /** 收货人。 */
    private String receiverName;

    /** 收货电话。 */
    private String phone;

    /** 收货地址描述。 */
    private String addressDetail;

    /** 归一化 x。 */
    private BigDecimal x;

    /** 归一化 y。 */
    private BigDecimal y;

    /** 是否默认：1 是，0 否。 */
    private Integer isDefault;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
