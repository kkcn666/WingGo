package com.winggo.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 订单明细实体（order_item）：保存菜品名称/价格/重量快照。
 */
@Data
@TableName("order_item")
public class OrderItem {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单 id。 */
    private Long orderId;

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

    /** 小计 = 单价 × 数量。 */
    private BigDecimal subtotal;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}
