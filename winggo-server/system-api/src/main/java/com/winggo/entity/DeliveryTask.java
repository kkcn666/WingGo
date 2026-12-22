package com.winggo.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 配送任务实体（delivery_task）。
 *
 * <p>表内 active_order_id 为数据库生成列（仅活跃状态非空，用于唯一约束），
 * 不映射到实体、不参与插入/更新。</p>
 */
@Data
@TableName("delivery_task")
public class DeliveryTask {

    /** 主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务号（唯一）。 */
    private String taskNo;

    /** 关联订单 id。 */
    private Long orderId;

    /** 执行无人机 id。 */
    private Long droneId;

    /** 起飞机巢 id。 */
    private Long nestId;

    /** 任务状态。 */
    private String status;

    /** 派单/创建时间。 */
    private LocalDateTime createdAt;

    /** 起飞时间。 */
    private LocalDateTime startedAt;

    /** 送达时间。 */
    private LocalDateTime deliveredAt;

    /** 返航到达/开始充电时间。 */
    private LocalDateTime returnedAt;

    /** 充电完成/任务结束时间。 */
    private LocalDateTime completedAt;

    /** 任务取消时间。 */
    private LocalDateTime cancelledAt;

    /** 任务取消原因。 */
    private String cancelReason;

    /** 任务异常原因。 */
    private String exceptionReason;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
