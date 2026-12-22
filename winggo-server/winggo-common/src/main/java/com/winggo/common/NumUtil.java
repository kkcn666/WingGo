package com.winggo.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 数值工具：金额/距离/电量统一 HALF_UP 舍入，避免浮点误差导致的展示不一致。
 */
public final class NumUtil {

    /** 电量下限。 */
    public static final BigDecimal ZERO = BigDecimal.ZERO;

    /** 电量上限。 */
    public static final BigDecimal HUNDRED = new BigDecimal("100");

    private NumUtil() {
    }

    /**
     * 对 BigDecimal 做 HALF_UP 舍入。
     *
     * @param value 原值
     * @param scale 小数位数
     * @return 舍入结果，null 安全
     */
    public static BigDecimal round(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP);
    }

    /**
     * 对 double 做 HALF_UP 舍入（先转 BigDecimal.valueOf 保留十进制语义）。
     *
     * @param value 原值
     * @param scale 小数位数
     * @return 舍入结果
     */
    public static BigDecimal round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }

    /**
     * 保证非负的 BigDecimal（null 视为 0）。
     *
     * @param value 原值
     * @return 非负值
     */
    public static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 把电量限制在 [0, 100] 并保留 1 位小数。
     *
     * @param value 原电量
     * @return 合法电量
     */
    public static BigDecimal clampBattery(BigDecimal value) {
        BigDecimal v = value == null ? ZERO : value;
        if (v.compareTo(ZERO) < 0) {
            v = ZERO;
        }
        if (v.compareTo(HUNDRED) > 0) {
            v = HUNDRED;
        }
        return v.setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * 将数值转成保留两位小数的金额。
     *
     * @param value 原值
     * @return 金额
     */
    public static BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
