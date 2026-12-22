package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.Dish;

/**
 * 菜品 Mapper。
 */
@Mapper
public interface DishMapper extends BaseMapper<Dish> {
}
