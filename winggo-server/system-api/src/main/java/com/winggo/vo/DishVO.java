package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 菜品 VO（含商家名、分类名与状态中文标签）。
 */
@Data
public class DishVO {

    /** 菜品 id。 */
    private Long id;

    /** 所属商家 id。 */
    private Long merchantId;

    /** 商家名称。 */
    private String merchantName;

    /** 分类 id。 */
    private Long categoryId;

    /** 分类名称。 */
    private String categoryName;

    /** 菜品名称。 */
    private String name;

    /** 描述。 */
    private String description;

    /** 单价（元，2 位小数）。 */
    private BigDecimal price;

    /** 单份重量（g）。 */
    private Integer weightGrams;

    /** 图片地址。 */
    private String imageUrl;

    /** 上下架状态：ON_SALE / OFF_SALE。 */
    private String status;

    /** 上下架中文标签。 */
    private String statusLabel;

    /** 审核状态：PENDING / APPROVED / REJECTED。 */
    private String auditStatus;

    /** 审核状态中文标签。 */
    private String auditLabel;

    /** 审核意见。 */
    private String auditRemark;

    /** 历史销量。 */
    private Integer salesCount;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
