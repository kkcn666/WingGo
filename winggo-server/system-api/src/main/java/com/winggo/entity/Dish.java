package com.winggo.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 菜品实体（dish）：软删除保留历史快照。
 */
@Data
@TableName("dish")
public class Dish {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属商家 id。 */
    private Long merchantId;

    /** 所属分类 id。 */
    private Long categoryId;

    /** 菜品名称。 */
    private String name;

    /** 描述。 */
    private String description;

    /** 单价（元）。 */
    private BigDecimal price;

    /** 单份重量（g）。 */
    private Integer weightGrams;

    /** 图片地址。 */
    private String imageUrl;

    /** 上下架：ON_SALE / OFF_SALE。 */
    private String status;

    /** 审核：PENDING / APPROVED / REJECTED。 */
    private String auditStatus;

    /** 审核意见。 */
    private String auditRemark;

    /** 历史销量（演示统计）。 */
    private Integer salesCount;

    /** 软删除：1 已删除，0 未删除。 */
    private Integer deleted;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
