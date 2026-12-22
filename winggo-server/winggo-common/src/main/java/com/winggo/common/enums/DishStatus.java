package com.winggo.common.enums;

import lombok.Getter;

/**
 * 菜品上下架状态枚举。
 */
@Getter
public enum DishStatus {

    ON_SALE("已上架"),
    OFF_SALE("已下架");

    /** 中文标签。 */
    private final String label;

    DishStatus(String label) {
        this.label = label;
    }

    /**
     * 是否为合法上下架状态编码。
     *
     * @param code 状态编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        return "ON_SALE".equals(code) || "OFF_SALE".equals(code);
    }

    /**
     * 获取中文标签；未知编码原样返回。
     *
     * @param code 状态编码
     * @return 中文标签
     */
    public static String labelOf(String code) {
        if ("ON_SALE".equals(code)) {
            return ON_SALE.label;
        }
        if ("OFF_SALE".equals(code)) {
            return OFF_SALE.label;
        }
        return code;
    }
}
