package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.DeliveryException;

/**
 * 配送异常记录 Mapper。
 */
@Mapper
public interface DeliveryExceptionMapper extends BaseMapper<DeliveryException> {
}
