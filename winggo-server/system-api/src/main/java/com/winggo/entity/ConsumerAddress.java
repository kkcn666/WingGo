package com.winggo.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 消费者收货地址实体（consumer_address）。
 */
@Data
@TableName("consumer_address")
public class ConsumerAddress {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属消费者用户 id。 */
    private Long userId;

    /** 收货人。 */
    private String receiverName;

    /** 收货电话。 */
    private String phone;

    /** 收货地址描述。 */
    private String addressDetail;

    /** 归一化坐标 x（0–1000）。 */
    private BigDecimal x;

    /** 归一化坐标 y（0–1000）。 */
    private BigDecimal y;

    /** 是否默认地址：1 是，0 否。 */
    private Integer isDefault;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
