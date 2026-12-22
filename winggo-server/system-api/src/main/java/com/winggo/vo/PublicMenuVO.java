package com.winggo.vo;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 公开菜单 VO（C-03）：已通过商家 + 分类 + 可售菜品。
 */
@Data
public class PublicMenuVO {

    /** 商家信息。 */
    private MerchantVO merchant;

    /** 分类列表（按 sortOrder 升序、id 升序）。 */
    private List<CategoryVO> categories = new ArrayList<>();

    /** 可售菜品（APPROVED + ON_SALE + 未删除，按分类排序、菜品 id 升序）。 */
    private List<DishVO> dishes = new ArrayList<>();
}
