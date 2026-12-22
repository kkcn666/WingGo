package com.winggo.common.enums;

import lombok.Getter;

/**
 * 审核状态枚举：商家入驻审核与菜品审核共用。
 */
@Getter
public enum AuditStatus {

    PENDING("待审核"),
    APPROVED("已通过"),
    REJECTED("已驳回");

    /** 中文标签。 */
    private final String label;

    AuditStatus(String label) {
        this.label = label;
    }

    /**
     * 是否为合法审核状态编码。
     *
     * @param code 状态编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        if (code == null) {
            return false;
        }
        for (AuditStatus value : values()) {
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
        for (AuditStatus value : values()) {
            if (value.name().equals(code)) {
                return value.label;
            }
        }
        return code;
    }
}
