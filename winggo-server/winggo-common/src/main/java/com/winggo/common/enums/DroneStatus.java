package com.winggo.common.enums;

import lombok.Getter;

/**
 * 无人机运行状态枚举（含中文标签）。
 */
@Getter
public enum DroneStatus {

    STANDBY("待命"),
    LOADING("待装"),
    DELIVERING("配送中"),
    LANDING("降落中"),
    RETURNING("返航"),
    CHARGING("充电");

    /** 中文标签。 */
    private final String label;

    DroneStatus(String label) {
        this.label = label;
    }

    /**
     * 是否为合法无人机状态编码。
     *
     * @param code 状态编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        if (code == null) {
            return false;
        }
        for (DroneStatus value : values()) {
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
        for (DroneStatus value : values()) {
            if (value.name().equals(code)) {
                return value.label;
            }
        }
        return code;
    }
}
