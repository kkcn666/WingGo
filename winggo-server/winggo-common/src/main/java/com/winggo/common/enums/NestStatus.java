package com.winggo.common.enums;

import lombok.Getter;

/**
 * 机巢启停状态枚举。
 */
@Getter
public enum NestStatus {

    ENABLED("启用"),
    DISABLED("停用");

    /** 中文标签。 */
    private final String label;

    NestStatus(String label) {
        this.label = label;
    }

    /**
     * 是否为合法机巢状态编码。
     *
     * @param code 状态编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        return "ENABLED".equals(code) || "DISABLED".equals(code);
    }

    /**
     * 获取中文标签；未知编码原样返回。
     *
     * @param code 状态编码
     * @return 中文标签
     */
    public static String labelOf(String code) {
        if ("ENABLED".equals(code)) {
            return ENABLED.label;
        }
        if ("DISABLED".equals(code)) {
            return DISABLED.label;
        }
        return code;
    }
}
