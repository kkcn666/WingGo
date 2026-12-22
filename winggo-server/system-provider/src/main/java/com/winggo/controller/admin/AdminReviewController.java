package com.winggo.controller.admin;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.PageResult;
import com.winggo.common.Result;
import com.winggo.security.RequireRole;
import com.winggo.service.ReviewService;
import com.winggo.vo.ReviewVO;

import lombok.RequiredArgsConstructor;

/**
 * 管理员评价查询接口（D-23）。
 */
@RestController
@RequestMapping("/v1/admin/reviews")
@RequireRole("ADMIN")
@RequiredArgsConstructor
public class AdminReviewController {

    private final ReviewService reviewService;

    /**
     * 评价分页列表（D-23）。
     *
     * @param page       页码
     * @param size       每页条数
     * @param merchantId 商家筛选
     * @param rating     评分筛选（1–5）
     * @return 分页评价
     */
    @GetMapping
    public Result<PageResult<ReviewVO>> list(@RequestParam(value = "page", required = false) Integer page,
                                             @RequestParam(value = "size", required = false) Integer size,
                                             @RequestParam(value = "merchantId", required = false) Long merchantId,
                                             @RequestParam(value = "rating", required = false) Integer rating) {
        return Result.success(reviewService.adminReviews(page, size, merchantId, rating));
    }
}
