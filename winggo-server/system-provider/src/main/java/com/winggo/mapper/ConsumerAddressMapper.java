package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.ConsumerAddress;

/**
 * 消费者收货地址 Mapper。
 */
@Mapper
public interface ConsumerAddressMapper extends BaseMapper<ConsumerAddress> {
}
