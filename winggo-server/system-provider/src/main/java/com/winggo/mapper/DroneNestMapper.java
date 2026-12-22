package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.DroneNest;

/**
 * 机巢 Mapper。
 */
@Mapper
public interface DroneNestMapper extends BaseMapper<DroneNest> {

    /**
     * 以行锁读取机巢，用于并发新增无人机时的容量校验。
     *
     * @param id 机巢 id
     * @return 机巢记录（不存在返回 null）
     */
    @Select("SELECT * FROM drone_nest WHERE id = #{id} FOR UPDATE")
    DroneNest selectByIdForUpdate(@Param("id") Long id);
}
