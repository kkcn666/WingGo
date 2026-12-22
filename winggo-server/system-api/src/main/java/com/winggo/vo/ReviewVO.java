package com.winggo.vo;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 评价 VO（tags 由 CSV 转为数组返回）。
 */
@Data
public class ReviewVO {

    /** 评价 id。 */
    private Long id;

    /** 订单 id。 */
    private Long orderId;

    /** 订单号。 */
    private String orderNo;

    /** 评价用户 id。 */
    private Long userId;

    /** 评价用户昵称。 */
    private String userNickname;

    /** 商家 id。 */
    private Long merchantId;

    /** 商家名称。 */
    private String merchantName;

    /** 评分 1–5。 */
    private Integer rating;

    /** 文字评价。 */
    private String content;

    /** 标签数组。 */
    private List<String> tags = new ArrayList<>();

    /** 评价时间。 */
    private LocalDateTime createdAt;
}
