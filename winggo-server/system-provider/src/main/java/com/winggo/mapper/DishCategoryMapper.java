package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.DishCategory;

/**
 * 菜品分类 Mapper。
 */
@Mapper
public interface DishCategoryMapper extends BaseMapper<DishCategory> {
}
