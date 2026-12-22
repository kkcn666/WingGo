package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.TracePoint;

/**
 * 模拟轨迹点 Mapper。
 */
@Mapper
public interface TracePointMapper extends BaseMapper<TracePoint> {
}
