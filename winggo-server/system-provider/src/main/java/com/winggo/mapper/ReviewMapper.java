package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.Review;

/**
 * 评价 Mapper。
 */
@Mapper
public interface ReviewMapper extends BaseMapper<Review> {
}
