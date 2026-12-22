package com.winggo.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 商家档案与入驻申请实体（merchant）：一个用户至多一个商家档案。
 */
@Data
@TableName("merchant")
public class Merchant {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 店主用户 id。 */
    private Long ownerUserId;

    /** 店铺名称（唯一）。 */
    private String shopName;

    /** 联系人。 */
    private String contactName;

    /** 联系电话。 */
    private String contactPhone;

    /** 店铺简介。 */
    private String description;

    /** 档口/取餐地址。 */
    private String addressDetail;

    /** 取餐点坐标 x。 */
    private BigDecimal pickupX;

    /** 取餐点坐标 y。 */
    private BigDecimal pickupY;

    /** 营业时间文案。 */
    private String businessHours;

    /** 店铺 Logo 地址。 */
    private String logoUrl;

    /** 审核状态：PENDING / APPROVED / REJECTED。 */
    private String status;

    /** 审核意见。 */
    private String auditRemark;

    /** 审核管理员 id。 */
    private Long auditedBy;

    /** 审核时间。 */
    private LocalDateTime auditedAt;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
