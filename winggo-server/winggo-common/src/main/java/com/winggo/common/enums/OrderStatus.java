package com.winggo.common.enums;

import lombok.Getter;

/**
 * 订单状态枚举（含中文标签），与数据库 orders.status 一致。
 */
@Getter
public enum OrderStatus {

    WAIT_ACCEPT("待接单"),
    ACCEPTED("已接单"),
    READY("已出餐/待派单"),
    ASSIGNED("已派单"),
    DELIVERING("配送中"),
    DELIVERED("已送达"),
    COMPLETED("已完成"),
    CANCELLED("已取消"),
    EXCEPTION("异常");

    /** 中文标签。 */
    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    /**
     * 是否为合法订单状态编码。
     *
     * @param code 状态编码
     * @return true 表示合法
     */
    public static boolean isValid(String code) {
        return parse(code) != null;
    }

    /**
     * 解析状态编码，非法返回 null。
     *
     * @param code 状态编码
     * @return 枚举或 null
     */
    public static OrderStatus parse(String code) {
        if (code == null) {
            return null;
        }
        for (OrderStatus value : values()) {
            if (value.name().equals(code)) {
                return value;
            }
        }
        return null;
    }

    /**
     * 获取中文标签；未知编码原样返回。
     *
     * @param code 状态编码
     * @return 中文标签
     */
    public static String labelOf(String code) {
        OrderStatus status = parse(code);
        return status == null ? code : status.label;
    }
}
