package com.winggo.controller.merchant;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.dto.DishDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.DishService;
import com.winggo.vo.CategoryVO;

import lombok.RequiredArgsConstructor;

/**
 * 商家分类管理接口（D-08 ~ D-11，仅已通过审核商家）。
 */
@RestController
@RequestMapping("/v1/merchant/categories")
@RequireRole("MERCHANT")
@RequiredArgsConstructor
public class MerchantCategoryController {

    private final DishService dishService;

    /**
     * 分类列表（D-08）。
     *
     * @return 分类列表
     */
    @GetMapping
    public Result<List<CategoryVO>> list() {
        return Result.success(dishService.listCategories());
    }

    /**
     * 新增分类（D-09）。
     *
     * @param request 分类请求
     * @return 分类 VO
     */
    @PostMapping
    public Result<CategoryVO> create(@RequestBody DishDtos.CategoryRequest request) {
        return Result.success(dishService.createCategory(request));
    }

    /**
     * 修改分类（D-10）。
     *
     * @param id      分类 id
     * @param request 分类请求
     * @return 分类 VO
     */
    @PutMapping("/{id}")
    public Result<CategoryVO> update(@PathVariable("id") Long id,
                                     @RequestBody DishDtos.CategoryRequest request) {
        return Result.success(dishService.updateCategory(id, request));
    }

    /**
     * 删除分类（D-11）：存在未删除菜品 → 40007。
     *
     * @param id 分类 id
     * @return 空数据成功响应
     */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable("id") Long id) {
        dishService.deleteCategory(id);
        return Result.success();
    }
}
