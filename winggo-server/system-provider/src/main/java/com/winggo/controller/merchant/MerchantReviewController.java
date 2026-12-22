package com.winggo.controller.merchant;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.PageResult;
import com.winggo.common.Result;
import com.winggo.security.RequireRole;
import com.winggo.service.ReviewService;
import com.winggo.vo.ReviewSummaryVO;
import com.winggo.vo.ReviewVO;

import lombok.RequiredArgsConstructor;

/**
 * 商家评价接口（D-21 / D-22，仅本店）。
 */
@RestController
@RequestMapping("/v1/merchant/reviews")
@RequireRole("MERCHANT")
@RequiredArgsConstructor
public class MerchantReviewController {

    private final ReviewService reviewService;

    /**
     * 本店评价分页（D-21）。
     *
     * @param page 页码
     * @param size 每页条数
     * @return 分页评价
     */
    @GetMapping
    public Result<PageResult<ReviewVO>> list(@RequestParam(value = "page", required = false) Integer page,
                                             @RequestParam(value = "size", required = false) Integer size) {
        return Result.success(reviewService.merchantReviews(page, size));
    }

    /**
     * 本店评价摘要（D-22）。
     *
     * @return 评价摘要
     */
    @GetMapping("/summary")
    public Result<ReviewSummaryVO> summary() {
        return Result.success(reviewService.merchantReviewSummary());
    }
}
