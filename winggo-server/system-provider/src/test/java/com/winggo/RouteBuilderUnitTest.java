package com.winggo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.winggo.common.OrderRules;
import com.winggo.service.EnergyMath;
import com.winggo.service.RouteBuilder;
import com.winggo.vo.TrackingVO;

/**
 * 纯单元测试：16 点模拟路线（与 seed 轨迹逐点对齐）、耗电公式（与 scripts/oracle_dispatch.py 对齐）、状态规则。
 */
class RouteBuilderUnitTest {

    private static final BigDecimal N1X = new BigDecimal("120.00");
    private static final BigDecimal N1Y = new BigDecimal("380.00");
    private static final BigDecimal PX = new BigDecimal("260.00");
    private static final BigDecimal PY = new BigDecimal("430.00");
    private static final BigDecimal RX = new BigDecimal("700.00");
    private static final BigDecimal RY = new BigDecimal("610.00");

    @Test
    @DisplayName("buildRoute：三段线性插值去接缝 = 16 点；与 seed 轨迹点（任务 2）完全一致")
    void buildRouteMatchesSeed() {
        List<TrackingVO.RoutePoint> route = RouteBuilder.buildRoute(N1X, N1Y, PX, PY, RX, RY);
        assertEquals(16, route.size());
        // 与 database/seed.sql 任务 2（订单 8）轨迹逐点对照（x,y,kind）
        String[][] expected = {
                {"120.00", "380.00", "NEST"},
                {"155.00", "392.50", "WAYPOINT"},
                {"190.00", "405.00", "WAYPOINT"},
                {"225.00", "417.50", "WAYPOINT"},
                {"260.00", "430.00", "PICKUP"},
                {"333.33", "460.00", "WAYPOINT"},
                {"406.67", "490.00", "WAYPOINT"},
                {"480.00", "520.00", "WAYPOINT"},
                {"553.33", "550.00", "WAYPOINT"},
                {"626.67", "580.00", "WAYPOINT"},
                {"700.00", "610.00", "DELIVERY"},
                {"584.00", "564.00", "WAYPOINT"},
                {"468.00", "518.00", "WAYPOINT"},
                {"352.00", "472.00", "WAYPOINT"},
                {"236.00", "426.00", "WAYPOINT"},
                {"120.00", "380.00", "NEST"}
        };
        for (int i = 0; i < 16; i++) {
            assertEquals(0, route.get(i).getX().compareTo(new BigDecimal(expected[i][0])), "x@" + (i + 1));
            assertEquals(0, route.get(i).getY().compareTo(new BigDecimal(expected[i][1])), "y@" + (i + 1));
            assertEquals(expected[i][2], route.get(i).getKind(), "kind@" + (i + 1));
        }
        long waypoints = route.stream().filter(p -> "WAYPOINT".equals(p.getKind())).count();
        assertEquals(12, waypoints);
        // 另一条机巢（850,350）也共 16 点，首点 NEST
        List<TrackingVO.RoutePoint> route2 = RouteBuilder.buildRoute(new BigDecimal("850"), new BigDecimal("350"), PX, PY, RX, RY);
        assertEquals(16, route2.size());
        assertEquals("NEST", route2.get(0).getKind());
        assertEquals(0, route2.get(0).getX().compareTo(new BigDecimal("850.00")));
        assertEquals("DELIVERY", route2.get(10).getKind());
        assertEquals(0, route2.get(10).getX().compareTo(new BigDecimal("700.00")));
        assertEquals("NEST", route2.get(15).getKind());
    }

    @Test
    @DisplayName("距离 2 位、能量/电量 1 位 HALF_UP；与 lead oracle 期望值（42.70/45.80/34.30/51.60/60.00）一致")
    void energyMatchesOracle() {
        assertEquals(148.66, RouteBuilder.distance2(N1X, N1Y, PX, PY).doubleValue(), 0.00001);
        assertEquals(595.40, RouteBuilder.distance2(new BigDecimal("850"), new BigDecimal("350"), PX, PY).doubleValue(), 0.00001);
        double rawNP1 = RouteBuilder.rawDistance(N1X, N1Y, PX, PY);
        double rawPD = RouteBuilder.rawDistance(PX, PY, RX, RY);
        double rawDN1 = RouteBuilder.rawDistance(RX, RY, N1X, N1Y);
        double rawNP2 = RouteBuilder.rawDistance(new BigDecimal("850"), new BigDecimal("350"), PX, PY);
        double rawDN2 = RouteBuilder.rawDistance(RX, RY, new BigDecimal("850"), new BigDecimal("350"));

        BigDecimal takeoff = new BigDecimal("2.0");
        BigDecimal per100 = new BigDecimal("2.5");
        BigDecimal landing = new BigDecimal("1.5");
        BigDecimal safety = new BigDecimal("8.0");

        // 订单 3（650g）：DRN-001 需 42.70，DRN-002 需 45.80
        BigDecimal out1 = EnergyMath.outboundEnergy(takeoff, per100, landing, rawNP1 + rawPD);
        BigDecimal ret1 = EnergyMath.returnEnergy(per100, rawDN1);
        assertEquals(new BigDecimal("19.1"), out1);
        assertEquals(new BigDecimal("15.6"), ret1);
        assertEquals(new BigDecimal("42.7"), EnergyMath.requiredEnergy(out1, ret1, safety));
        BigDecimal out2 = EnergyMath.outboundEnergy(takeoff, per100, landing, rawNP2 + rawPD);
        BigDecimal ret2 = EnergyMath.returnEnergy(per100, rawDN2);
        assertEquals(new BigDecimal("30.3"), out2);
        assertEquals(new BigDecimal("7.5"), ret2);
        assertEquals(new BigDecimal("45.8"), EnergyMath.requiredEnergy(out2, ret2, safety));

        // 订单 4（830g，收货点 320,760）：DRN-001 需 34.30，DRN-002 需 51.60
        BigDecimal r4x = new BigDecimal("320");
        BigDecimal r4y = new BigDecimal("760");
        double np1 = RouteBuilder.rawDistance(N1X, N1Y, PX, PY);
        double pd = RouteBuilder.rawDistance(PX, PY, r4x, r4y);
        double dn1 = RouteBuilder.rawDistance(r4x, r4y, N1X, N1Y);
        double np2 = RouteBuilder.rawDistance(new BigDecimal("850"), new BigDecimal("350"), PX, PY);
        double dn2 = RouteBuilder.rawDistance(r4x, r4y, new BigDecimal("850"), new BigDecimal("350"));
        assertEquals(new BigDecimal("34.3"), EnergyMath.requiredEnergy(
                EnergyMath.outboundEnergy(takeoff, per100, landing, np1 + pd), EnergyMath.returnEnergy(per100, dn1), safety));
        assertEquals(new BigDecimal("51.6"), EnergyMath.requiredEnergy(
                EnergyMath.outboundEnergy(takeoff, per100, landing, np2 + pd), EnergyMath.returnEnergy(per100, dn2), safety));

        // 订单 5（1800g，收货点 900,900）：DRN-002 需 60.00
        double pd5 = RouteBuilder.rawDistance(PX, PY, new BigDecimal("900"), new BigDecimal("900"));
        double dn25 = RouteBuilder.rawDistance(new BigDecimal("900"), new BigDecimal("900"), new BigDecimal("850"), new BigDecimal("350"));
        assertEquals(new BigDecimal("60.0"), EnergyMath.requiredEnergy(
                EnergyMath.outboundEnergy(takeoff, per100, landing, rawNP2 + pd5), EnergyMath.returnEnergy(per100, dn25), safety));
    }

    @Test
    @DisplayName("扣电：START_DELIVERY 不含 landing 且 delta 不预舍入 → 92→74.4；landing→72.9；return→57.3；边界 clamp")
    void batteryDeduction() {
        double rawNP = RouteBuilder.rawDistance(N1X, N1Y, PX, PY);
        double rawPD = RouteBuilder.rawDistance(PX, PY, RX, RY);
        double rawDN = RouteBuilder.rawDistance(RX, RY, N1X, N1Y);
        BigDecimal startDelta = EnergyMath.startDeliveryDelta(new BigDecimal("2.0"), new BigDecimal("2.5"), rawNP + rawPD);
        // 2 + 2.5 * 624.0548... / 100 = 17.6013815...
        assertEquals(17.6013815, startDelta.doubleValue(), 0.00001);
        BigDecimal afterStart = EnergyMath.applyDelta(new BigDecimal("92.00"), startDelta);
        assertEquals(new BigDecimal("74.4"), afterStart);
        BigDecimal afterLanding = EnergyMath.applyDelta(afterStart, EnergyMath.landingDelta(new BigDecimal("1.5")));
        assertEquals(new BigDecimal("72.9"), afterLanding);
        BigDecimal afterReturn = EnergyMath.applyDelta(afterLanding, EnergyMath.returnDelta(new BigDecimal("2.5"), rawDN));
        assertEquals(new BigDecimal("57.3"), afterReturn);
        // 边界：不足时钳制为 0；超过 100 钳制为 100
        assertEquals(new BigDecimal("0.0"), EnergyMath.applyDelta(new BigDecimal("1.0"), new BigDecimal("5.0")));
        assertEquals(new BigDecimal("100.0"), EnergyMath.applyDelta(new BigDecimal("99.99"), new BigDecimal("0.01")));
    }

    @Test
    @DisplayName("OrderRules：推进事件映射、可取消/可登记异常边界")
    void orderRules() {
        assertEquals(List.of("START_DELIVERY"), OrderRules.allowedEvents("LOADING"));
        assertEquals(List.of("BEGIN_LANDING"), OrderRules.allowedEvents("DELIVERING"));
        assertEquals(List.of("CONFIRM_DELIVERED"), OrderRules.allowedEvents("LANDING"));
        assertEquals(List.of("CONFIRM_RETURNED"), OrderRules.allowedEvents("RETURNING"));
        assertEquals(List.of("COMPLETE_CHARGING"), OrderRules.allowedEvents("CHARGING"));
        assertTrue(OrderRules.allowedEvents("COMPLETED").isEmpty());
        assertTrue(OrderRules.allowedEvents("CANCELLED").isEmpty());
        assertTrue(OrderRules.allowedEvents("EXCEPTION").isEmpty());
        assertTrue(OrderRules.allowedEvents(null).isEmpty());

        assertTrue(OrderRules.canCancel("WAIT_ACCEPT", null, null));
        assertTrue(OrderRules.canCancel("ACCEPTED", null, null));
        assertTrue(OrderRules.canCancel("READY", null, null));
        assertTrue(OrderRules.canCancel("READY", "CANCELLED", null));
        assertTrue(OrderRules.canCancel("ASSIGNED", "LOADING", "LOADING"));
        assertFalse(OrderRules.canCancel("ASSIGNED", "LOADING", "DELIVERING"));
        assertFalse(OrderRules.canCancel("ASSIGNED", "DELIVERING", "DELIVERING"));
        assertFalse(OrderRules.canCancel("DELIVERING", "DELIVERING", "DELIVERING"));
        assertFalse(OrderRules.canCancel("DELIVERED", "RETURNING", "RETURNING"));
        assertFalse(OrderRules.canCancel("COMPLETED", "COMPLETED", "STANDBY"));

        assertTrue(OrderRules.canRegisterException("READY", null));
        assertTrue(OrderRules.canRegisterException("READY", "CANCELLED"));
        assertFalse(OrderRules.canRegisterException("READY", "LOADING"));
        assertTrue(OrderRules.canRegisterException("ASSIGNED", "LOADING"));
        assertFalse(OrderRules.canRegisterException("ASSIGNED", "DELIVERING"));
        assertTrue(OrderRules.canRegisterException("DELIVERING", "DELIVERING"));
        assertTrue(OrderRules.canRegisterException("DELIVERING", "LANDING"));
        assertFalse(OrderRules.canRegisterException("DELIVERING", "RETURNING"));
        assertFalse(OrderRules.canRegisterException("WAIT_ACCEPT", null));
        assertFalse(OrderRules.canRegisterException("COMPLETED", "COMPLETED"));
    }
}
