package com.winggo.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 菜品分类、菜品与审核相关请求 DTO。
 */
public final class DishDtos {

    private DishDtos() {
    }

    /**
     * 分类新增/修改请求（修改时字段可部分缺省）。
     */
    @Data
    public static class CategoryRequest {

        /** 分类名（1–30 字，同商家唯一）。 */
        private String name;

        /** 排序值（升序，默认 0）。 */
        private Integer sortOrder;
    }

    /**
     * 菜品新增/修改请求。
     *
     * <p>新增时 status 缺省 OFF_SALE；显式传 ON_SALE 可保留，但公开可售仍要求 APPROVED。
     * 修改时忽略 status，并强制 auditStatus=PENDING、status=OFF_SALE。</p>
     */
    @Data
    public static class DishRequest {

        /** 菜品名称（1–60 字）。 */
        private String name;

        /** 分类 id。 */
        private Long categoryId;

        /** 描述（≤255）。 */
        private String description;

        /** 单价（>0，最多两位小数）。 */
        private BigDecimal price;

        /** 单份重量（1–10000g）。 */
        private Integer weightGrams;

        /** 图片地址（≤255）。 */
        private String imageUrl;

        /** 上下架状态（可选，ON_SALE / OFF_SALE）。 */
        private String status;
    }

    /**
     * 菜品上下架请求（D-16）。
     */
    @Data
    public static class DishStatusRequest {

        /** 目标状态：ON_SALE / OFF_SALE。 */
        @NotBlank(message = "status 不能为空")
        private String status;
    }
}
