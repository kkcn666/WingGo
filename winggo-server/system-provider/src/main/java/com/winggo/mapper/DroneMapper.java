package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.Drone;

/**
 * 无人机 Mapper。
 */
@Mapper
public interface DroneMapper extends BaseMapper<Drone> {
}
