package com.winggo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.PageResult;
import com.winggo.common.PageUtils;
import com.winggo.common.UserContext;
import com.winggo.common.UserPrincipal;
import com.winggo.common.enums.AuditStatus;
import com.winggo.common.enums.OrderStatus;
import com.winggo.dto.OrderDtos;
import com.winggo.entity.Merchant;
import com.winggo.entity.OrderEntity;
import com.winggo.entity.Review;
import com.winggo.entity.SysUser;
import com.winggo.mapper.MerchantMapper;
import com.winggo.mapper.OrderMapper;
import com.winggo.mapper.ReviewMapper;
import com.winggo.mapper.SysUserMapper;
import com.winggo.vo.ReviewSummaryVO;
import com.winggo.vo.ReviewVO;

import lombok.RequiredArgsConstructor;

/**
 * 评价服务：消费者评价（仅本人 COMPLETED 订单、每单一次）、商家评价列表/摘要、管理员评价列表。
 */
@Service
@RequiredArgsConstructor
public class ReviewService {

    private final ReviewMapper reviewMapper;
    private final OrderMapper orderMapper;
    private final SysUserMapper sysUserMapper;
    private final MerchantMapper merchantMapper;
    private final CacheService cacheService;

    /**
     * 提交评价（E-07）。
     *
     * <p>校验顺序：订单存在 → 归属 → 仅 COMPLETED（90001）→ 未评价（90000）→ 评分 1–5（90002）→ 内容/标签（10001）。</p>
     *
     * @param orderId 订单 id
     * @param request 评价请求
     * @return 评价 VO
     */
    @Transactional
    public ReviewVO createReview(Long orderId, OrderDtos.ReviewRequest request) {
        UserPrincipal principal = UserContext.requireUser();
        if (!principal.isCustomer()) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
        }
        OrderEntity order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
        if (!order.getCustomerId().equals(principal.getUserId())) {
            throw new BusinessException(ErrorCode.DATA_FORBIDDEN, "无权评价他人订单");
        }
        if (!OrderStatus.COMPLETED.name().equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.REVIEW_NOT_ALLOWED);
        }
        long existing = reviewMapper.selectCount(new LambdaQueryWrapper<Review>().eq(Review::getOrderId, orderId));
        if (existing > 0) {
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_EXISTS);
        }

        Integer rating = request.getRating();
        if (rating == null || rating < 1 || rating > 5) {
            throw new BusinessException(ErrorCode.REVIEW_RATING_INVALID);
        }
        String content = request.getContent() == null ? null : request.getContent().trim();
        if (content != null && content.length() > 500) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "评价内容最多 500 个字符");
        }
        List<String> tags = validateTags(request.getTags());

        Review review = new Review();
        review.setOrderId(orderId);
        review.setUserId(principal.getUserId());
        review.setMerchantId(order.getMerchantId());
        review.setRating(rating);
        review.setContent(content == null || content.isEmpty() ? null : content);
        review.setTags(tags.isEmpty() ? null : String.join(",", tags));
        try {
            reviewMapper.insert(review);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.REVIEW_ALREADY_EXISTS);
        }
        cacheService.evictOrderDetail(orderId);
        Review saved = reviewMapper.selectById(review.getId());
        return buildReviewVOs(List.of(saved)).get(0);
    }

    /**
     * 商家查看本店评价分页（D-21）。
     *
     * @param page 页码
     * @param size 每页条数
     * @return 分页评价
     */
    public PageResult<ReviewVO> merchantReviews(Integer page, Integer size) {
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        Merchant merchant = requireApprovedMerchant();
        Page<Review> result = reviewMapper.selectPage(new Page<>(p.page(), p.size()),
                new LambdaQueryWrapper<Review>()
                        .eq(Review::getMerchantId, merchant.getId())
                        .orderByDesc(Review::getCreatedAt)
                        .orderByDesc(Review::getId));
        List<ReviewVO> items = buildReviewVOs(result.getRecords());
        for (ReviewVO item : items) {
            item.setOrderId(null);
            item.setOrderNo(null);
            item.setUserId(null);
            item.setUserNickname("匿名顾客");
        }
        return PageResult.of(items, result.getTotal(), p.page(), p.size());
    }

    /**
     * 商家评价摘要（D-22）：均分 2 位小数、评价数、5→1 星分布。
     *
     * @return 评价摘要
     */
    public ReviewSummaryVO merchantReviewSummary() {
        Merchant merchant = requireApprovedMerchant();
        return summaryForMerchant(merchant.getId());
    }

    /**
     * 管理员评价分页列表（D-23）。
     *
     * @param page       页码
     * @param size       每页条数
     * @param merchantId 商家 id（可选）
     * @param rating     评分（可选，1–5）
     * @return 分页评价
     */
    public PageResult<ReviewVO> adminReviews(Integer page, Integer size, Long merchantId, Integer rating) {
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        LambdaQueryWrapper<Review> wrapper = new LambdaQueryWrapper<>();
        if (merchantId != null) {
            wrapper.eq(Review::getMerchantId, merchantId);
        }
        if (rating != null) {
            if (rating < 1 || rating > 5) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "rating 须为 1–5");
            }
            wrapper.eq(Review::getRating, rating);
        }
        wrapper.orderByDesc(Review::getCreatedAt).orderByDesc(Review::getId);
        Page<Review> result = reviewMapper.selectPage(new Page<>(p.page(), p.size()), wrapper);
        return PageResult.of(buildReviewVOs(result.getRecords()), result.getTotal(), p.page(), p.size());
    }

    /**
     * 计算某商家评价摘要。
     *
     * @param merchantId 商家 id
     * @return 评价摘要
     */
    public ReviewSummaryVO summaryForMerchant(Long merchantId) {
        List<Review> reviews = reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                .eq(Review::getMerchantId, merchantId));
        int[] dist = new int[6];
        long sum = 0;
        for (Review review : reviews) {
            int r = review.getRating() == null ? 0 : review.getRating();
            if (r >= 1 && r <= 5) {
                dist[r]++;
            }
            sum += r;
        }
        ReviewSummaryVO vo = new ReviewSummaryVO();
        vo.setReviewCount(reviews.size());
        vo.setAverageRating(reviews.isEmpty() ? new BigDecimal("0.00")
                : BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(reviews.size()), 2, RoundingMode.HALF_UP));
        List<ReviewSummaryVO.RatingCount> distribution = new ArrayList<>();
        for (int star = 5; star >= 1; star--) {
            distribution.add(new ReviewSummaryVO.RatingCount(star, dist[star]));
        }
        vo.setRatingDistribution(distribution);
        return vo;
    }

    /**
     * 批量组装评价 VO（补订单号、用户昵称、商家名，CSV 标签转数组）。
     *
     * @param reviews 评价实体列表
     * @return 评价 VO 列表
     */
    public List<ReviewVO> buildReviewVOs(List<Review> reviews) {
        List<ReviewVO> result = new ArrayList<>();
        if (reviews == null || reviews.isEmpty()) {
            return result;
        }
        Set<Long> orderIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        Set<Long> merchantIds = new HashSet<>();
        for (Review review : reviews) {
            orderIds.add(review.getOrderId());
            userIds.add(review.getUserId());
            merchantIds.add(review.getMerchantId());
        }
        Map<Long, String> orderNoMap = new HashMap<>();
        for (OrderEntity order : orderMapper.selectBatchIds(orderIds)) {
            orderNoMap.put(order.getId(), order.getOrderNo());
        }
        Map<Long, String> userMap = new HashMap<>();
        for (SysUser user : sysUserMapper.selectBatchIds(userIds)) {
            userMap.put(user.getId(), user.getNickname());
        }
        Map<Long, String> merchantMap = new HashMap<>();
        for (Merchant merchant : merchantMapper.selectBatchIds(merchantIds)) {
            merchantMap.put(merchant.getId(), merchant.getShopName());
        }
        for (Review review : reviews) {
            ReviewVO vo = new ReviewVO();
            vo.setId(review.getId());
            vo.setOrderId(review.getOrderId());
            vo.setOrderNo(orderNoMap.get(review.getOrderId()));
            vo.setUserId(review.getUserId());
            vo.setUserNickname(userMap.get(review.getUserId()));
            vo.setMerchantId(review.getMerchantId());
            vo.setMerchantName(merchantMap.get(review.getMerchantId()));
            vo.setRating(review.getRating());
            vo.setContent(review.getContent());
            vo.setTags(parseTags(review.getTags()));
            vo.setCreatedAt(review.getCreatedAt());
            result.add(vo);
        }
        return result;
    }

    /**
     * 校验标签：最多 5 个、每个 1–20 字、不允许包含英文逗号；去重保序。
     *
     * @param raw 原始标签
     * @return 清洗后的标签
     */
    private List<String> validateTags(List<String> raw) {
        if (raw == null) {
            return new ArrayList<>();
        }
        if (raw.size() > 5) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "评价标签最多 5 个");
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String tag : raw) {
            if (tag == null || tag.isBlank()) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "评价标签不能为空");
            }
            String t = tag.trim();
            if (t.length() > 20) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "每个评价标签最多 20 个字符");
            }
            if (t.contains(",")) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "评价标签不能包含英文逗号");
            }
            cleaned.add(t);
        }
        return new ArrayList<>(cleaned);
    }

    /**
     * 解析 CSV 标签为数组。
     *
     * @param csv CSV 文本
     * @return 标签数组
     */
    private List<String> parseTags(String csv) {
        List<String> tags = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return tags;
        }
        for (String tag : csv.split(",")) {
            String t = tag.trim();
            if (!t.isEmpty()) {
                tags.add(t);
            }
        }
        return tags;
    }

    /**
     * 校验当前商家已通过审核。
     *
     * @return 商家实体
     */
    private Merchant requireApprovedMerchant() {
        UserPrincipal principal = UserContext.requireUser();
        Merchant merchant = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getOwnerUserId, principal.getUserId()).last("LIMIT 1"));
        if (merchant == null || !AuditStatus.APPROVED.name().equals(merchant.getStatus())) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_APPROVED);
        }
        return merchant;
    }
}
