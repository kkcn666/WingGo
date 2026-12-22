package com.winggo.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 订单评价实体（review）：一个订单仅可评价一次。
 */
@Data
@TableName("review")
public class Review {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单 id（唯一）。 */
    private Long orderId;

    /** 评价消费者用户 id。 */
    private Long userId;

    /** 被评价商家 id。 */
    private Long merchantId;

    /** 评分 1–5。 */
    private Integer rating;

    /** 文字评价。 */
    private String content;

    /** 标签 CSV（最多 5 个，每个 ≤20 字）。 */
    private String tags;

    /** 创建时间。 */
    private LocalDateTime createdAt;
}
