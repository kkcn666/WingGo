package com.winggo.controller.admin;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.PageResult;
import com.winggo.common.Result;
import com.winggo.dto.MerchantDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.DishService;
import com.winggo.vo.DishVO;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 管理员菜品审核接口（D-18 ~ D-20）。
 */
@RestController
@RequestMapping("/v1/admin/dishes")
@RequireRole("ADMIN")
@RequiredArgsConstructor
public class AdminDishController {

    private final DishService dishService;

    /**
     * 菜品分页列表（D-18，未删除）。
     *
     * @param page        页码
     * @param size        每页条数
     * @param merchantId  商家筛选
     * @param auditStatus 审核状态筛选
     * @param status      上下架状态筛选
     * @param keyword     菜名关键字
     * @return 分页菜品
     */
    @GetMapping
    public Result<PageResult<DishVO>> list(@RequestParam(value = "page", required = false) Integer page,
                                           @RequestParam(value = "size", required = false) Integer size,
                                           @RequestParam(value = "merchantId", required = false) Long merchantId,
                                           @RequestParam(value = "auditStatus", required = false) String auditStatus,
                                           @RequestParam(value = "status", required = false) String status,
                                           @RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(dishService.adminDishes(page, size, merchantId, auditStatus, status, keyword));
    }

    /**
     * 菜品详情（D-19）。
     *
     * @param id 菜品 id
     * @return 菜品 VO
     */
    @GetMapping("/{id}")
    public Result<DishVO> get(@PathVariable("id") Long id) {
        return Result.success(dishService.adminDish(id));
    }

    /**
     * 审核菜品（D-20）：仅 PENDING 可审；驳回必填原因并下架；通过置 APPROVED。
     *
     * @param id      菜品 id
     * @param request 审核请求
     * @return 审核后的菜品
     */
    @PostMapping("/{id}/audit")
    public Result<DishVO> audit(@PathVariable("id") Long id,
                                @Valid @RequestBody MerchantDtos.AuditRequest request) {
        return Result.success(dishService.auditDish(id, request));
    }
}
