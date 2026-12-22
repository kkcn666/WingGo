package com.winggo.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 模拟轨迹点实体（trace_point）：只保存“已走过”的轨迹，完整路线由坐标重建。
 */
@Data
@TableName("trace_point")
public class TracePoint {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单 id。 */
    private Long orderId;

    /** 配送任务 id。 */
    private Long taskId;

    /** 无人机 id。 */
    private Long droneId;

    /** 任务内顺序号（从 1 递增）。 */
    private Integer seq;

    /** 归一化 x。 */
    private BigDecimal x;

    /** 归一化 y。 */
    private BigDecimal y;

    /** 点类型：NEST / PICKUP / DELIVERY / WAYPOINT。 */
    private String pointType;

    /** 展示标签。 */
    private String label;

    /** 记录时间。 */
    private LocalDateTime recordedAt;
}
