package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.DeliveryTask;

/**
 * 配送任务 Mapper。
 */
@Mapper
public interface DeliveryTaskMapper extends BaseMapper<DeliveryTask> {
}
