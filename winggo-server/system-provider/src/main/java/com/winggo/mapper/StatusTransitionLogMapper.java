package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.StatusTransitionLog;

/**
 * 状态流转审计日志 Mapper。
 */
@Mapper
public interface StatusTransitionLogMapper extends BaseMapper<StatusTransitionLog> {
}
