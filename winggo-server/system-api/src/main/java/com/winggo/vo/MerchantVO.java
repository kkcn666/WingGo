package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 商家档案/入驻申请 VO（含评分聚合与可售菜品数）。
 */
@Data
public class MerchantVO {

    /** 商家 id。 */
    private Long id;

    /** 店主用户 id。 */
    private Long ownerUserId;

    /** 店铺名称。 */
    private String shopName;

    /** 联系人。 */
    private String contactName;

    /** 联系电话。 */
    private String contactPhone;

    /** 店铺简介。 */
    private String description;

    /** 档口/取餐地址。 */
    private String addressDetail;

    /** 取餐点 x。 */
    private BigDecimal pickupX;

    /** 取餐点 y。 */
    private BigDecimal pickupY;

    /** 营业时间文案。 */
    private String businessHours;

    /** Logo 地址。 */
    private String logoUrl;

    /** 审核状态：PENDING / APPROVED / REJECTED。 */
    private String status;

    /** 审核状态中文标签。 */
    private String statusLabel;

    /** 审核意见。 */
    private String auditRemark;

    /** 审核时间。 */
    private LocalDateTime auditedAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;

    /** 平均评分（2 位小数，无评价为 0）。 */
    private BigDecimal rating;

    /** 评价数量。 */
    private Integer reviewCount;

    /** 可售菜品数（未删除、已通过审核且已上架）。 */
    private Integer dishCount;
}
