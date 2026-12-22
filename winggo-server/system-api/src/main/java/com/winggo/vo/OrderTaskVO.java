package com.winggo.vo;

import java.time.LocalDateTime;

import lombok.Data;

/**
 * 订单详情内嵌的最近配送任务信息。
 */
@Data
public class OrderTaskVO {

    /** 任务 id。 */
    private Long id;

    /** 任务号。 */
    private String taskNo;

    /** 任务状态。 */
    private String status;

    /** 状态中文标签。 */
    private String statusLabel;

    /** 无人机 id。 */
    private Long droneId;

    /** 起飞机巢 id。 */
    private Long nestId;

    /** 创建/派单时间。 */
    private LocalDateTime createdAt;

    /** 起飞时间。 */
    private LocalDateTime startedAt;

    /** 送达时间。 */
    private LocalDateTime deliveredAt;

    /** 返航到达/开始充电时间。 */
    private LocalDateTime returnedAt;

    /** 充电完成/任务结束时间。 */
    private LocalDateTime completedAt;
}
