package com.winggo.vo;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 当前登录人对订单的可用操作（服务端按角色、归属与状态实时计算，不缓存角色化动作）。
 */
@Data
public class OrderActionsVO {

    /** 商家接单。 */
    private boolean accept;

    /** 商家拒单。 */
    private boolean reject;

    /** 商家上报出餐。 */
    private boolean ready;

    /** 取消订单（消费者本人或管理员，按状态判定）。 */
    private boolean cancel;

    /** 消费者确认收货。 */
    private boolean confirmReceipt;

    /** 消费者评价。 */
    private boolean review;

    /** 管理员派单（READY）。 */
    private boolean dispatch;

    /** 管理员登记异常（按状态判定）。 */
    private boolean exception;

    /** 管理员可用的配送推进事件。 */
    private List<String> advanceEvents = new ArrayList<>();

    /** 管理员可用的异常处理决定：["CLOSE"] 或 ["CLOSE","REOPEN"]。 */
    private List<String> resolveException = new ArrayList<>();
}
