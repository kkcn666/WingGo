package com.winggo.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 无人机档案与运行态实体（drone）。
 *
 * <p>status / batteryPercent / currentLoadGrams / currentTaskId 为运行态字段，
 * 只允许派单与集中状态机修改，普通档案编辑不触碰。</p>
 */
@Data
@TableName("drone")
public class Drone {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 无人机编号（唯一）。 */
    private String code;

    /** 型号。 */
    private String model;

    /** 所属机巢 id。 */
    private Long nestId;

    /** 最大载重（g）。 */
    private Integer maxPayloadGrams;

    /** 额定续航（分钟，档案参数）。 */
    private Integer ratedEnduranceMinutes;

    /** 额定耗电参数（%/100 坐标单位，档案展示；派单统一用全局配置）。 */
    @TableField("energy_per_100_units")
    private BigDecimal energyPer100Units;

    /** 当前电量（0–100，运行态）。 */
    private BigDecimal batteryPercent;

    /** 运行状态（运行态）。 */
    private String status;

    /** 当前载重（g，运行态）。 */
    private Integer currentLoadGrams;

    /** 当前活跃配送任务 id（运行态，逻辑引用）。 */
    private Long currentTaskId;

    /** 备注。 */
    private String remark;

    /** 乐观锁版本（预留）。 */
    private Integer version;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
