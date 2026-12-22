package com.winggo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import com.winggo.common.NumUtil;
import com.winggo.vo.TrackingVO;

/**
 * 模拟轨迹算法（后端与前端共用语义）。
 *
 * <p>三段线性插值：机巢→取餐点 4 等分共 5 点、取餐点→收货点 6 等分共 7 点、
 * 收货点→机巢 5 等分共 6 点；拼接时去掉接缝重复点，共 16 点。
 * 点类型：第 1 点 NEST、第 5 点 PICKUP、第 11 点 DELIVERY、第 16 点 NEST，其余 WAYPOINT。</p>
 */
public final class RouteBuilder {

    /** 完整路线点数。 */
    public static final int ROUTE_SIZE = 16;

    private RouteBuilder() {
    }

    /**
     * 计算两点间的原始欧氏距离（未舍入，用于能量估算）。
     *
     * @param x1 点 1 x
     * @param y1 点 1 y
     * @param x2 点 2 x
     * @param y2 点 2 y
     * @return 原始距离
     */
    public static double rawDistance(BigDecimal x1, BigDecimal y1, BigDecimal x2, BigDecimal y2) {
        double dx = x1.doubleValue() - x2.doubleValue();
        double dy = y1.doubleValue() - y2.doubleValue();
        return Math.hypot(dx, dy);
    }

    /**
     * 计算两点间距离并 HALF_UP 保留 2 位小数。
     *
     * @param x1 点 1 x
     * @param y1 点 1 y
     * @param x2 点 2 x
     * @param y2 点 2 y
     * @return 2 位小数距离
     */
    public static BigDecimal distance2(BigDecimal x1, BigDecimal y1, BigDecimal x2, BigDecimal y2) {
        return NumUtil.round(rawDistance(x1, y1, x2, y2), 2);
    }

    /**
     * 构建完整 16 点模拟路线。
     *
     * @param nestX     机巢 x
     * @param nestY     机巢 y
     * @param pickupX   取餐点 x
     * @param pickupY   取餐点 y
     * @param receiverX 收货点 x
     * @param receiverY 收货点 y
     * @return 16 个路线点（坐标 2 位小数）
     */
    public static List<TrackingVO.RoutePoint> buildRoute(BigDecimal nestX, BigDecimal nestY,
                                                         BigDecimal pickupX, BigDecimal pickupY,
                                                         BigDecimal receiverX, BigDecimal receiverY) {
        List<TrackingVO.RoutePoint> route = new ArrayList<>(ROUTE_SIZE);
        // leg1：机巢 → 取餐点，4 等分共 5 点（含两端）
        for (int i = 0; i <= 4; i++) {
            String kind = i == 0 ? "NEST" : (i == 4 ? "PICKUP" : "WAYPOINT");
            route.add(point(lerp(nestX, pickupX, i, 4), lerp(nestY, pickupY, i, 4), kind));
        }
        // leg2：取餐点 → 收货点，6 等分共 7 点（去掉起点接缝，新增 6 点）
        for (int i = 1; i <= 6; i++) {
            String kind = i == 6 ? "DELIVERY" : "WAYPOINT";
            route.add(point(lerp(pickupX, receiverX, i, 6), lerp(pickupY, receiverY, i, 6), kind));
        }
        // leg3：收货点 → 机巢，5 等分共 6 点（去掉起点接缝，新增 5 点）
        for (int i = 1; i <= 5; i++) {
            String kind = i == 5 ? "NEST" : "WAYPOINT";
            route.add(point(lerp(receiverX, nestX, i, 5), lerp(receiverY, nestY, i, 5), kind));
        }
        return route;
    }

    /**
     * 线性插值并 HALF_UP 保留 2 位小数。
     *
     * @param from 起点
     * @param to   终点
     * @param i    第 i 段（0..n）
     * @param n    总段数
     * @return 插值坐标
     */
    private static BigDecimal lerp(BigDecimal from, BigDecimal to, int i, int n) {
        BigDecimal step = to.subtract(from).multiply(BigDecimal.valueOf(i))
                .divide(BigDecimal.valueOf(n), 10, RoundingMode.HALF_UP);
        return from.add(step).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 构造路线点。
     *
     * @param x    x
     * @param y    y
     * @param kind 点类型
     * @return 路线点
     */
    private static TrackingVO.RoutePoint point(BigDecimal x, BigDecimal y, String kind) {
        TrackingVO.RoutePoint p = new TrackingVO.RoutePoint();
        p.setX(x);
        p.setY(y);
        p.setKind(kind);
        return p;
    }
}
