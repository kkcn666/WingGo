package com.winggo.vo;

import java.math.BigDecimal;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 商家评价摘要 VO。
 */
@Data
public class ReviewSummaryVO {

    /** 平均评分（2 位小数；无评价为 0）。 */
    private BigDecimal averageRating;

    /** 评价总数。 */
    private Integer reviewCount;

    /** 评分分布（5 分 → 1 分）。 */
    private List<RatingCount> ratingDistribution;

    /**
     * 单个评分档位的数量。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RatingCount {

        /** 星级 1–5。 */
        private Integer rating;

        /** 数量。 */
        private Integer count;
    }
}
