package com.winggo.vo;

import java.time.LocalDateTime;

import lombok.Data;

/**
 * 订单时间线项：由 status_transition_log（resource_type=ORDER）按时间升序生成。
 */
@Data
public class TimelineItemVO {

    /** 到达状态编码。 */
    private String status;

    /** 到达状态中文标签。 */
    private String statusLabel;

    /** 事件编码，如 ORDER_CREATED / ORDER_ACCEPTED / …。 */
    private String event;

    /** 发生时间。 */
    private LocalDateTime time;

    /** 备注/原因。 */
    private String remark;

    /** 操作角色：CUSTOMER / MERCHANT / ADMIN / SYSTEM。 */
    private String operatorRole;
}
