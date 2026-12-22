package com.winggo.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 统一状态流转审计日志实体（status_transition_log）：ORDER / DRONE / TASK 三类资源。
 */
@Data
@TableName("status_transition_log")
public class StatusTransitionLog {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 资源类型：ORDER / DRONE / TASK。 */
    private String resourceType;

    /** 资源 id。 */
    private Long resourceId;

    /** 相关订单 id（便于时间线查询）。 */
    private Long orderId;

    /** 迁移前状态（创建可空）。 */
    private String fromStatus;

    /** 迁移后状态。 */
    private String toStatus;

    /** 事件编码。 */
    private String event;

    /** 操作人 id（系统事件可空）。 */
    private Long operatorId;

    /** 操作角色：CUSTOMER / MERCHANT / ADMIN / SYSTEM。 */
    private String operatorRole;

    /** 备注/原因。 */
    private String remark;

    /** 发生时间。 */
    private LocalDateTime createdAt;
}
