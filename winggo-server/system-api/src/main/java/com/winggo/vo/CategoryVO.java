package com.winggo.vo;

import java.time.LocalDateTime;

import lombok.Data;

/**
 * 菜品分类 VO。
 */
@Data
public class CategoryVO {

    /** 分类 id。 */
    private Long id;

    /** 所属商家 id。 */
    private Long merchantId;

    /** 分类名。 */
    private String name;

    /** 排序值（升序）。 */
    private Integer sortOrder;

    /** 分类下菜品数（公开菜单=可售数；商家管理=未删除数）。 */
    private Integer dishCount;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}
