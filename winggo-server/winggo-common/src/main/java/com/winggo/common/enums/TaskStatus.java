package com.winggo.common.enums;

import java.util.Arrays;
import java.util.List;

import lombok.Getter;

/**
 * 配送任务状态枚举（含中文标签与“活跃任务”判定）。
 */
@Getter
public enum TaskStatus {

    LOADING("待装"),
    DELIVERING("配送中"),
    LANDING("降落中"),
    RETURNING("返航中"),
    CHARGING("充电中"),
    COMPLETED("已完成"),
    CANCELLED("已取消"),
    EXCEPTION("异常");

    /** 活跃任务状态：与 delivery_task.active_order_id 生成列定义保持一致。 */
    public static final List<String> ACTIVE_STATUSES =
            Arrays.asList("LOADING", "DELIVERING", "LANDING", "RETURNING", "CHARGING");

    /** 中文标签。 */
    private final String label;

    TaskStatus(String label) {
        this.label = label;
    }

    /**
     * 是否为活跃任务状态。
     *
     * @param code 状态编码
     * @return true 表示活跃
     */
    public static boolean isActive(String code) {
        return code != null && ACTIVE_STATUSES.contains(code);
    }

    /**
     * 是否为合法任务状态编码。
     *
     * @param code 状态编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        if (code == null) {
            return false;
        }
        for (TaskStatus value : values()) {
            if (value.name().equals(code)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 获取中文标签；未知编码原样返回。
     *
     * @param code 状态编码
     * @return 中文标签
     */
    public static String labelOf(String code) {
        if (code == null) {
            return null;
        }
        for (TaskStatus value : values()) {
            if (value.name().equals(code)) {
                return value.label;
            }
        }
        return code;
    }
}
