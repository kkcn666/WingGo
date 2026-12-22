package com.winggo.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 商家入驻、商家资料与审核相关请求 DTO。
 */
public final class MerchantDtos {

    private MerchantDtos() {
    }

    /**
     * 商家入驻申请（D-01）。
     */
    @Data
    public static class MerchantApplicationRequest {

        /** 店铺名称（1–80 字，唯一）。 */
        @NotBlank(message = "店铺名称不能为空")
        @Size(max = 80, message = "店铺名称最多 80 个字符")
        private String shopName;

        /** 联系人。 */
        @NotBlank(message = "联系人不能为空")
        @Size(max = 50, message = "联系人最多 50 个字符")
        private String contactName;

        /** 联系电话。 */
        @NotBlank(message = "联系电话不能为空")
        @Size(max = 20, message = "联系电话最多 20 个字符")
        private String contactPhone;

        /** 档口/取餐地址。 */
        @NotBlank(message = "取餐地址不能为空")
        @Size(max = 255, message = "取餐地址最多 255 个字符")
        private String addressDetail;

        /** 取餐点 x（0–1000）。 */
        @NotNull(message = "取餐点坐标 x 不能为空")
        @DecimalMin(value = "0", message = "取餐点坐标 x 须在 0–1000 之间")
        @DecimalMax(value = "1000", message = "取餐点坐标 x 须在 0–1000 之间")
        private BigDecimal pickupX;

        /** 取餐点 y（0–1000）。 */
        @NotNull(message = "取餐点坐标 y 不能为空")
        @DecimalMin(value = "0", message = "取餐点坐标 y 须在 0–1000 之间")
        @DecimalMax(value = "1000", message = "取餐点坐标 y 须在 0–1000 之间")
        private BigDecimal pickupY;

        /** 营业时间文案。 */
        @NotBlank(message = "营业时间不能为空")
        @Size(max = 80, message = "营业时间最多 80 个字符")
        private String businessHours;

        /** 店铺简介（可选）。 */
        @Size(max = 255, message = "店铺简介最多 255 个字符")
        private String description;

        /** 店铺 Logo 地址（可选）。 */
        @Size(max = 255, message = "Logo 地址最多 255 个字符")
        private String logoUrl;
    }

    /**
     * 商家资料修改（D-07）：仅更新非空字段，不改变审核状态。
     */
    @Data
    public static class MerchantUpdateRequest {

        /** 店铺名称。 */
        private String shopName;

        /** 联系人。 */
        private String contactName;

        /** 联系电话。 */
        private String contactPhone;

        /** 店铺简介（可传空串清空）。 */
        private String description;

        /** 档口/取餐地址。 */
        private String addressDetail;

        /** 取餐点 x。 */
        private BigDecimal pickupX;

        /** 取餐点 y。 */
        private BigDecimal pickupY;

        /** 营业时间。 */
        private String businessHours;

        /** 店铺 Logo 地址（可传空串清空）。 */
        private String logoUrl;
    }

    /**
     * 审核请求（商家入驻 D-05 / 菜品 D-20 共用）。
     */
    @Data
    public static class AuditRequest {

        /** 是否通过：true 通过，false 驳回。 */
        @NotNull(message = "approved 不能为空")
        private Boolean approved;

        /** 审核意见（驳回必填）。 */
        private String remark;
    }
}
