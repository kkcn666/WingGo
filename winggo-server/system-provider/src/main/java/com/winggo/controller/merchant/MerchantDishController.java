package com.winggo.controller.merchant;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.PageResult;
import com.winggo.common.Result;
import com.winggo.dto.DishDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.DishService;
import com.winggo.vo.DishVO;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 商家菜品管理接口（D-12 ~ D-17，仅已通过审核商家且仅本店）。
 */
@RestController
@RequestMapping("/v1/merchant/dishes")
@RequireRole("MERCHANT")
@RequiredArgsConstructor
public class MerchantDishController {

    private final DishService dishService;

    /**
     * 本店菜品分页（D-12）。
     *
     * @param page        页码
     * @param size        每页条数
     * @param keyword     菜名关键字
     * @param categoryId  分类 id
     * @param status      上下架状态
     * @param auditStatus 审核状态
     * @return 分页菜品
     */
    @GetMapping
    public Result<PageResult<DishVO>> list(@RequestParam(value = "page", required = false) Integer page,
                                           @RequestParam(value = "size", required = false) Integer size,
                                           @RequestParam(value = "keyword", required = false) String keyword,
                                           @RequestParam(value = "categoryId", required = false) Long categoryId,
                                           @RequestParam(value = "status", required = false) String status,
                                           @RequestParam(value = "auditStatus", required = false) String auditStatus) {
        return Result.success(dishService.merchantDishes(page, size, keyword, categoryId, status, auditStatus));
    }

    /**
     * 本店菜品详情（D-13）。
     *
     * @param id 菜品 id
     * @return 菜品 VO
     */
    @GetMapping("/{id}")
    public Result<DishVO> get(@PathVariable("id") Long id) {
        return Result.success(dishService.merchantDish(id));
    }

    /**
     * 新增菜品（D-14）：强制 PENDING；status 缺省 OFF_SALE。
     *
     * @param request 菜品请求
     * @return 菜品 VO
     */
    @PostMapping
    public Result<DishVO> create(@RequestBody DishDtos.DishRequest request) {
        return Result.success(dishService.createDish(request));
    }

    /**
     * 修改菜品（D-15）：内容更新后强制 PENDING + OFF_SALE 并清空审核意见。
     *
     * @param id      菜品 id
     * @param request 菜品请求
     * @return 菜品 VO
     */
    @PutMapping("/{id}")
    public Result<DishVO> update(@PathVariable("id") Long id, @RequestBody DishDtos.DishRequest request) {
        return Result.success(dishService.updateDish(id, request));
    }

    /**
     * 上下架菜品（D-16）：未通过审核不可上架（40013）。
     *
     * @param id      菜品 id
     * @param request 上下架请求
     * @return 菜品 VO
     */
    @PatchMapping("/{id}/status")
    public Result<DishVO> updateStatus(@PathVariable("id") Long id,
                                       @Valid @RequestBody DishDtos.DishStatusRequest request) {
        return Result.success(dishService.updateDishStatus(id, request));
    }

    /**
     * 软删除菜品（D-17）。
     *
     * @param id 菜品 id
     * @return 空数据成功响应
     */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable("id") Long id) {
        dishService.deleteDish(id);
        return Result.success();
    }
}
