package com.winggo.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 无人机机巢实体（drone_nest）。
 */
@Data
@TableName("drone_nest")
public class DroneNest {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 机巢编号（唯一）。 */
    private String code;

    /** 机巢名称（唯一）。 */
    private String name;

    /** 所在位置说明。 */
    private String locationName;

    /** 归一化坐标 x（0–1000）。 */
    private BigDecimal x;

    /** 归一化坐标 y（0–1000）。 */
    private BigDecimal y;

    /** 容量（1–20）。 */
    private Integer capacity;

    /** 状态：ENABLED / DISABLED。 */
    private String status;

    /** 备注。 */
    private String remark;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
