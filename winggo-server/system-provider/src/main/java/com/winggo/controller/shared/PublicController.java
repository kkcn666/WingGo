package com.winggo.controller.shared;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.security.PublicAccess;
import com.winggo.service.DishService;
import com.winggo.service.MerchantService;
import com.winggo.vo.DishVO;
import com.winggo.vo.MerchantVO;
import com.winggo.vo.PublicMenuVO;

import lombok.RequiredArgsConstructor;

/**
 * 公开菜单接口（C-01 ~ C-04，无需登录）。
 */
@PublicAccess
@RestController
@RequestMapping("/v1/public")
@RequiredArgsConstructor
public class PublicController {

    private final MerchantService merchantService;
    private final DishService dishService;

    /**
     * 已通过审核商家列表（C-01，按 id 升序）。
     *
     * @return 商家列表
     */
    @GetMapping("/merchants")
    public Result<List<MerchantVO>> merchants() {
        return Result.success(merchantService.listPublicMerchants());
    }

    /**
     * 商家详情（C-02，非 APPROVED 返回 404/40000）。
     *
     * @param merchantId 商家 id
     * @return 商家 VO
     */
    @GetMapping("/merchants/{merchantId}")
    public Result<MerchantVO> merchant(@PathVariable("merchantId") Long merchantId) {
        return Result.success(merchantService.getPublicMerchant(merchantId));
    }

    /**
     * 公开菜单（C-03）：仅 APPROVED 商家 + APPROVED + ON_SALE 且未删除菜品。
     *
     * @param merchantId 商家 id
     * @return 菜单
     */
    @GetMapping("/merchants/{merchantId}/menu")
    public Result<PublicMenuVO> menu(@PathVariable("merchantId") Long merchantId) {
        return Result.success(dishService.publicMenu(merchantId));
    }

    /**
     * 公开菜品详情（C-04）：不可售/不存在统一 404/40008。
     *
     * @param dishId 菜品 id
     * @return 菜品 VO
     */
    @GetMapping("/dishes/{dishId}")
    public Result<DishVO> dish(@PathVariable("dishId") Long dishId) {
        return Result.success(dishService.publicDish(dishId));
    }
}
