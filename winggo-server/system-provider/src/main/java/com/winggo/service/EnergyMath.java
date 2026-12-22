package com.winggo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.winggo.common.NumUtil;

/**
 * 派单与配送耗电公式（全部阈值来自 winggo.dispatch.* 全局配置）。
 *
 * <p>口径（与 scripts/oracle_dispatch.py 一致）：距离展示值 2 位 HALF_UP；能量/电量 1 位 HALF_UP；
 * 能量公式使用**未舍入的原始欧氏距离**；START_DELIVERY 的扣电 delta 不含 landing（landing 在
 * BEGIN_LANDING 单独扣），delta 不预先舍入。</p>
 */
public final class EnergyMath {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private EnergyMath() {
    }

    /**
     * 去程预计耗电 = round1(takeoff + per100 * 原始去程距离 / 100 + landing)。
     *
     * @param takeoff       固定起飞耗电
     * @param per100        每 100 单位耗电
     * @param landing       固定降落耗电
     * @param rawOutbound   原始去程距离（机巢→取餐点 + 取餐点→收货点）
     * @return 1 位小数去程耗电
     */
    public static BigDecimal outboundEnergy(BigDecimal takeoff, BigDecimal per100, BigDecimal landing,
                                            double rawOutbound) {
        BigDecimal variable = per100.multiply(BigDecimal.valueOf(rawOutbound))
                .divide(HUNDRED, 10, RoundingMode.HALF_UP);
        return takeoff.add(variable).add(landing).setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * 返航预计耗电 = round1(per100 * 原始返航距离 / 100)。
     *
     * @param per100     每 100 单位耗电
     * @param rawReturn  原始返航距离（收货点→机巢）
     * @return 1 位小数返航耗电
     */
    public static BigDecimal returnEnergy(BigDecimal per100, double rawReturn) {
        BigDecimal variable = per100.multiply(BigDecimal.valueOf(rawReturn))
                .divide(HUNDRED, 10, RoundingMode.HALF_UP);
        return variable.setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * 所需电量 = round1(去程 + 返航 + 安全余量)。
     *
     * @param outboundEnergy 去程耗电
     * @param returnEnergy   返航耗电
     * @param safetyMargin   安全余量
     * @return 1 位小数所需电量
     */
    public static BigDecimal requiredEnergy(BigDecimal outboundEnergy, BigDecimal returnEnergy,
                                            BigDecimal safetyMargin) {
        return outboundEnergy.add(returnEnergy).add(safetyMargin).setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * START_DELIVERY 扣电 delta：takeoff + per100 * 原始去程距离 / 100（不含 landing，不预先舍入）。
     *
     * @param takeoff     固定起飞耗电
     * @param per100      每 100 单位耗电
     * @param rawOutbound 原始去程距离
     * @return 未舍入 delta
     */
    public static BigDecimal startDeliveryDelta(BigDecimal takeoff, BigDecimal per100, double rawOutbound) {
        return takeoff.add(per100.multiply(BigDecimal.valueOf(rawOutbound))
                .divide(HUNDRED, 10, RoundingMode.HALF_UP));
    }

    /**
     * BEGIN_LANDING 扣电 delta：固定降落耗电。
     *
     * @param landing 固定降落耗电
     * @return delta
     */
    public static BigDecimal landingDelta(BigDecimal landing) {
        return landing;
    }

    /**
     * CONFIRM_RETURNED 扣电 delta：per100 * 原始返航距离 / 100（不预先舍入）。
     *
     * @param per100    每 100 单位耗电
     * @param rawReturn 原始返航距离
     * @return 未舍入 delta
     */
    public static BigDecimal returnDelta(BigDecimal per100, double rawReturn) {
        return per100.multiply(BigDecimal.valueOf(rawReturn)).divide(HUNDRED, 10, RoundingMode.HALF_UP);
    }

    /**
     * 扣电：battery = clamp(round1(battery - delta), 0, 100)。
     *
     * @param battery 当前电量
     * @param delta   扣减量
     * @return 新电量（1 位小数，0–100）
     */
    public static BigDecimal applyDelta(BigDecimal battery, BigDecimal delta) {
        BigDecimal value = NumUtil.nz(battery).subtract(delta);
        return NumUtil.clampBattery(value);
    }
}
