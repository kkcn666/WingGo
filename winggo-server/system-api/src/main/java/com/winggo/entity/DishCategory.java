package com.winggo.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 商家菜品分类实体（dish_category）。
 */
@Data
@TableName("dish_category")
public class DishCategory {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属商家 id。 */
    private Long merchantId;

    /** 分类名（同商家内唯一）。 */
    private String name;

    /** 排序值，升序。 */
    private Integer sortOrder;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
