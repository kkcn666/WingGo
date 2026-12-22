package com.winggo.common.enums;

import lombok.Getter;

/**
 * 系统角色枚举（含中文标签）。
 */
@Getter
public enum Role {

    ADMIN("平台管理员"),
    MERCHANT("商家"),
    CUSTOMER("消费者");

    /** 中文标签。 */
    private final String label;

    Role(String label) {
        this.label = label;
    }

    /**
     * 获取中文标签；未知编码原样返回。
     *
     * @param code 角色编码
     * @return 中文标签
     */
    public static String labelOf(String code) {
        if (code == null) {
            return null;
        }
        for (Role value : values()) {
            if (value.name().equals(code)) {
                return value.label;
            }
        }
        return code;
    }
}
