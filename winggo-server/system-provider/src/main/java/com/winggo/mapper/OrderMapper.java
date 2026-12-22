package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.OrderEntity;

/**
 * 订单 Mapper。
 */
@Mapper
public interface OrderMapper extends BaseMapper<OrderEntity> {
}
