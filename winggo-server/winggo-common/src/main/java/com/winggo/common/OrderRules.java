package com.winggo.common;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.winggo.common.enums.OrderStatus;
import com.winggo.common.enums.TaskStatus;

/**
 * 订单/任务状态规则纯函数（供详情 availableActions、追踪 allowedEvents 与状态机共用，确保口径一致）。
 */
public final class OrderRules {

    /** 活跃任务状态集合（与 delivery_task.active_order_id 生成列一致）。 */
    private static final List<String> ACTIVE = TaskStatus.ACTIVE_STATUSES;

    private OrderRules() {
    }

    /**
     * 根据任务状态返回唯一合法推进事件；非活跃/终态返回 null。
     *
     * @param taskStatus 任务状态
     * @return 事件编码或 null
     */
    public static String eventForTaskStatus(String taskStatus) {
        if (TaskStatus.LOADING.name().equals(taskStatus)) {
            return "START_DELIVERY";
        }
        if (TaskStatus.DELIVERING.name().equals(taskStatus)) {
            return "BEGIN_LANDING";
        }
        if (TaskStatus.LANDING.name().equals(taskStatus)) {
            return "CONFIRM_DELIVERED";
        }
        if (TaskStatus.RETURNING.name().equals(taskStatus)) {
            return "CONFIRM_RETURNED";
        }
        if (TaskStatus.CHARGING.name().equals(taskStatus)) {
            return "COMPLETE_CHARGING";
        }
        return null;
    }

    /**
     * 当前活跃任务允许的推进事件列表（无活跃任务为 []）。
     *
     * @param taskStatus 最近任务状态（可空）
     * @return 事件列表（0 或 1 个）
     */
    public static List<String> allowedEvents(String taskStatus) {
        String event = eventForTaskStatus(taskStatus);
        if (event == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(Collections.singletonList(event));
    }

    /**
     * 是否处于活跃任务状态。
     *
     * @param taskStatus 任务状态
     * @return true 表示活跃
     */
    public static boolean isActiveTask(String taskStatus) {
        return taskStatus != null && ACTIVE.contains(taskStatus);
    }

    /**
     * 当前是否可取消订单：WAIT_ACCEPT/ACCEPTED/READY，或 ASSIGNED 且任务与无人机仍处于 LOADING（未起飞）。
     *
     * @param orderStatus 订单状态
     * @param taskStatus  最近任务状态（可空）
     * @param droneStatus 最近任务无人机当前状态（可空）
     * @return true 表示可取消
     */
    public static boolean canCancel(String orderStatus, String taskStatus, String droneStatus) {
        if (OrderStatus.WAIT_ACCEPT.name().equals(orderStatus)
                || OrderStatus.ACCEPTED.name().equals(orderStatus)
                || OrderStatus.READY.name().equals(orderStatus)) {
            return true;
        }
        if (OrderStatus.ASSIGNED.name().equals(orderStatus)) {
            return TaskStatus.LOADING.name().equals(taskStatus) && "LOADING".equals(droneStatus);
        }
        return false;
    }

    /**
     * 当前是否可登记异常：READY 且无活跃任务；ASSIGNED 且任务 LOADING；DELIVERING 且任务 DELIVERING/LANDING。
     *
     * @param orderStatus 订单状态
     * @param taskStatus  最近任务状态（可空）
     * @return true 表示可登记
     */
    public static boolean canRegisterException(String orderStatus, String taskStatus) {
        if (OrderStatus.READY.name().equals(orderStatus)) {
            return !isActiveTask(taskStatus);
        }
        if (OrderStatus.ASSIGNED.name().equals(orderStatus)) {
            return TaskStatus.LOADING.name().equals(taskStatus);
        }
        if (OrderStatus.DELIVERING.name().equals(orderStatus)) {
            return TaskStatus.DELIVERING.name().equals(taskStatus) || TaskStatus.LANDING.name().equals(taskStatus);
        }
        return false;
    }
}
