package com.winggo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.fasterxml.jackson.databind.JsonNode;
import com.winggo.support.BaseApiTest;

/**
 * 派单、全链路状态机、电量/轨迹、取消释放、异常登记/恢复/关闭、并发互斥集成测试。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class DispatchDeliveryIntegrationTest extends BaseApiTest {

    private static final String NOTICE = "飞行轨迹、位置、电量与预计送达时间均为教学模拟数据，不代表真实飞行。";

    private Map<String, JsonNode> byCode(JsonNode candidates) {
        Map<String, JsonNode> map = new LinkedHashMap<>();
        for (JsonNode c : candidates) {
            map.put(c.get("droneCode").asText(), c);
        }
        return map;
    }

    private List<String> codes(JsonNode candidates) {
        List<String> list = new ArrayList<>();
        for (JsonNode c : candidates) {
            list.add(c.get("droneCode").asText());
        }
        return list;
    }

    @Test
    @DisplayName("候选判定：全量 7 机、过滤原因可读、eligible 按距离→电量→id 排序赋 rank；订单 3/4/5/6 数值与 oracle 一致")
    void candidateFilteringSortingAndReasons() {
        String admin = login("admin");
        JsonNode cl = get("/admin/dispatch/orders/3/candidates", admin);
        assertEquals(3, cl.get("orderId").asInt());
        assertEquals(650, cl.get("orderWeightGrams").asInt());
        assertEquals(2, cl.get("eligibleCount").asInt());
        assertEquals(7, cl.get("candidates").size());
        assertEquals(List.of("DRN-001", "DRN-002", "DRN-003", "DRN-004", "DRN-005", "DRN-006", "DRN-007"),
                codes(cl.get("candidates")));
        Map<String, JsonNode> by = byCode(cl.get("candidates"));

        JsonNode d1 = by.get("DRN-001");
        assertTrue(d1.get("eligible").asBoolean());
        assertEquals(1, d1.get("rank").asInt());
        assertNumber(d1.get("distanceToPickup"), 148.66);
        assertNumber(d1.get("outboundDistance"), 624.06);
        assertNumber(d1.get("returnDistance"), 623.94);
        assertNumber(d1.get("estimatedOutboundEnergy"), 19.1);
        assertNumber(d1.get("estimatedReturnEnergy"), 15.6);
        assertNumber(d1.get("requiredEnergy"), 42.70);
        assertNumber(d1.get("batteryPercent"), 92.0);
        assertEquals(1500, d1.get("maxPayloadGrams").asInt());
        assertEquals(0, d1.get("currentLoadGrams").asInt());
        assertEquals(1500, d1.get("remainingPayloadGrams").asInt());
        assertEquals(650, d1.get("orderWeightGrams").asInt());
        assertEquals("STANDBY", d1.get("status").asText());
        assertEquals("待命", d1.get("statusLabel").asText());
        assertEquals("ENABLED", d1.get("nestStatus").asText());
        assertEquals("东区起飞点", d1.get("nestName").asText());
        assertEquals("翼航 W1", d1.get("model").asText());
        assertTrue(d1.get("energyEnough").asBoolean());
        assertTrue(d1.get("payloadEnough").asBoolean());
        assertTrue(d1.get("nestAvailable").asBoolean());
        assertTrue(d1.get("statusReady").asBoolean());
        assertEquals(0, d1.get("reasons").size());

        JsonNode d2 = by.get("DRN-002");
        assertTrue(d2.get("eligible").asBoolean());
        assertEquals(2, d2.get("rank").asInt());
        assertNumber(d2.get("distanceToPickup"), 595.4);
        assertNumber(d2.get("outboundDistance"), 1070.79);
        assertNumber(d2.get("returnDistance"), 300.17);
        assertNumber(d2.get("estimatedOutboundEnergy"), 30.3);
        assertNumber(d2.get("estimatedReturnEnergy"), 7.5);
        assertNumber(d2.get("requiredEnergy"), 45.8);

        JsonNode d3 = by.get("DRN-003");
        assertFalse(d3.get("eligible").asBoolean());
        assertTrue(d3.get("rank").isNull());
        assertTrue(d3.get("reasons").toString().contains("电量不足"));
        assertTrue(d3.get("reasons").toString().contains("42.70"));
        assertTrue(d3.get("reasons").toString().contains("22.00"));
        assertFalse(d3.get("energyEnough").asBoolean());
        assertTrue(d3.get("statusReady").asBoolean());

        JsonNode d4 = by.get("DRN-004");
        assertFalse(d4.get("eligible").asBoolean());
        assertFalse(d4.get("payloadEnough").asBoolean());
        assertTrue(d4.get("reasons").toString().contains("载重不足：当前载重 0g + 订单 650g > 最大载重 600g"));

        assertTrue(by.get("DRN-005").get("reasons").toString().contains("状态非待命（CHARGING）"));
        assertTrue(by.get("DRN-006").get("reasons").toString().contains("状态非待命（DELIVERING）"));
        JsonNode d7 = by.get("DRN-007");
        assertFalse(d7.get("eligible").asBoolean());
        assertFalse(d7.get("nestAvailable").asBoolean());
        assertTrue(d7.get("reasons").toString().contains("机巢已停用"));
        assertEquals("DISABLED", d7.get("nestStatus").asText());

        JsonNode th = cl.get("thresholds");
        assertNumber(th.get("energyPer100Units"), 2.5);
        assertNumber(th.get("takeoffEnergyPercent"), 2.0);
        assertNumber(th.get("landingEnergyPercent"), 1.5);
        assertNumber(th.get("safetyMarginPercent"), 8.0);
        assertNumber(th.get("chargingTargetPercent"), 100.0);

        // 订单 4：DRN-001 需 34.30 / DRN-002 需 51.60
        JsonNode cl4 = get("/admin/dispatch/orders/4/candidates", admin);
        assertEquals(2, cl4.get("eligibleCount").asInt());
        Map<String, JsonNode> by4 = byCode(cl4.get("candidates"));
        assertNumber(by4.get("DRN-001").get("requiredEnergy"), 34.3);
        assertEquals(1, by4.get("DRN-001").get("rank").asInt());
        assertNumber(by4.get("DRN-002").get("requiredEnergy"), 51.6);
        assertEquals(2, by4.get("DRN-002").get("rank").asInt());

        // 订单 5（1800g）：无候选；DRN-002 电量不足需 60.00 > 55.00；DRN-006 同时有状态与载重原因
        JsonNode cl5 = get("/admin/dispatch/orders/5/candidates", admin);
        assertEquals(0, cl5.get("eligibleCount").asInt());
        Map<String, JsonNode> by5 = byCode(cl5.get("candidates"));
        for (JsonNode c : cl5.get("candidates")) {
            assertFalse(c.get("eligible").asBoolean());
            assertTrue(c.get("rank").isNull());
        }
        String r2 = by5.get("DRN-002").get("reasons").toString();
        assertTrue(r2.contains("电量不足：需 60.00%，当前 55.00%"), r2);
        assertTrue(by5.get("DRN-001").get("reasons").toString().contains("载重不足"));
        String r6 = by5.get("DRN-006").get("reasons").toString();
        assertTrue(r6.contains("状态非待命（DELIVERING）") && r6.contains("载重不足"), r6);

        // 订单 6（3600g）：全部载重不足
        JsonNode cl6 = get("/admin/dispatch/orders/6/candidates", admin);
        assertEquals(0, cl6.get("eligibleCount").asInt());
        for (JsonNode c : cl6.get("candidates")) {
            assertTrue(c.get("reasons").toString().contains("载重不足"), c.get("droneCode").asText());
        }

        // 非 READY 订单 60001；不存在 50000；非管理员 30002
        assertEquals(60001, fail("GET", "/admin/dispatch/orders/1/candidates", 409, admin, null).code());
        assertEquals(50000, fail("GET", "/admin/dispatch/orders/99999/candidates", 404, admin, null).code());
        assertEquals(30002, fail("GET", "/admin/dispatch/orders/3/candidates", 403, login("customer1"), null).code());
        assertEquals(30002, fail("GET", "/admin/dispatch/orders/3/candidates", 403, login("merchant1"), null).code());
    }

    @Test
    @DisplayName("无候选 409/60000（data=DispatchFailureVO，状态不变）；人工选机不合格 60004（data 含候选与原因）")
    void noCandidateAndManualAssignValidation() {
        String admin = login("admin");
        long tasksBefore = dbLong("SELECT COUNT(*) FROM delivery_task");
        JsonNode pendingBefore = get("/admin/dispatch/pending", admin);

        Api noCandidate = fail("POST", "/admin/dispatch/orders/5/auto", 409, admin, map());
        assertEquals(60000, noCandidate.code());
        JsonNode data = noCandidate.data();
        assertFalse(data.get("success").asBoolean());
        assertEquals(5, data.get("orderId").asInt());
        assertEquals(dbString("SELECT order_no FROM orders WHERE id=5"), data.get("orderNo").asText());
        assertEquals(0, data.get("eligibleCount").asInt());
        assertEquals(7, data.get("candidates").size());
        assertNotNull(data.get("reason").asText());
        assertNotNull(data.get("thresholds"));
        assertTrue(data.get("candidates").toString().contains("电量不足"));
        assertTrue(data.get("candidates").toString().contains("DRN-002"));

        // 状态没有被误改
        JsonNode o5 = get("/orders/5", admin);
        assertEquals("READY", o5.get("status").asText());
        assertTrue(o5.get("taskId").isNull());
        assertTrue(o5.get("assignedAt").isNull());
        assertEquals("STANDBY", get("/admin/drones/2", admin).get("status").asText());
        assertTrue(get("/admin/drones/2", admin).get("currentTaskId").isNull());
        assertEquals(tasksBefore, dbLong("SELECT COUNT(*) FROM delivery_task"));
        assertEquals(pendingBefore.size(), get("/admin/dispatch/pending", admin).size());
        assertEquals(0, dbLong("SELECT COUNT(*) FROM delivery_task WHERE order_id=5"));

        // 人工选不合格机 → 60004，data 含 candidate/reasons 且平铺 eligible=false
        Api badAssign = fail("POST", "/admin/dispatch/orders/5/assign", 409, admin, map("droneId", 2));
        assertEquals(60004, badAssign.code());
        JsonNode badData = badAssign.data();
        assertFalse(badData.get("eligible").asBoolean());
        assertFalse(badData.get("success").asBoolean());
        assertEquals(5, badData.get("orderId").asInt());
        assertEquals(2, badData.get("droneId").asInt());
        assertEquals("DRN-002", badData.get("candidate").get("droneCode").asText());
        assertFalse(badData.get("candidate").get("eligible").asBoolean());
        assertTrue(badData.get("reasons").toString().contains("电量不足"));
        assertEquals(badData.get("reasons"), badData.get("candidate").get("reasons"));
        assertEquals("READY", get("/orders/5", admin).get("status").asText());
        assertEquals("STANDBY", get("/admin/drones/2", admin).get("status").asText());

        // 候选不存在 60006；缺 droneId 10001；不合格（载重）60004
        assertEquals(60006, fail("POST", "/admin/dispatch/orders/5/assign", 404, admin, map("droneId", 99999)).code());
        assertEquals(10001, fail("POST", "/admin/dispatch/orders/5/assign", 400, admin, map()).code());
        Api payloadBad = fail("POST", "/admin/dispatch/orders/3/assign", 409, admin, map("droneId", 4));
        assertEquals(60004, payloadBad.code());
        assertTrue(payloadBad.data().get("reasons").toString().contains("载重不足"));
        assertEquals(tasksBefore, dbLong("SELECT COUNT(*) FROM delivery_task"));
    }

    @Test
    @DisplayName("自动派单：DRN-001、任务/无人机/订单一致、初始 5/16 轨迹与三线日志；重复派单幂等；缓存失效")
    void autoDispatchIdempotentAndCacheEviction() {
        String admin = login("admin");
        String c2 = login("customer2");
        String orderNo4 = dbString("SELECT order_no FROM orders WHERE id=4");

        JsonNode r = post("/admin/dispatch/orders/4/auto", admin, map());
        assertTrue(r.get("success").asBoolean());
        assertFalse(r.get("idempotent").asBoolean());
        assertEquals(4, r.get("orderId").asInt());
        assertEquals(orderNo4, r.get("orderNo").asText());
        long taskId = r.get("taskId").asLong();
        assertEquals(1, r.get("droneId").asInt());
        assertEquals("DRN-001", r.get("droneCode").asText());
        assertEquals("LOADING", r.get("droneStatus").asText());
        assertNumber(r.get("droneBatteryPercent"), 92.0);
        assertTrue(r.get("taskNo").asText().matches("^DT\\d{18}$"), "taskNo=" + r.get("taskNo").asText());
        assertNotNull(r.get("assignedAt").asText());
        assertFalse(r.get("message").asText().isBlank());

        JsonNode o = get("/orders/4", admin);
        assertEquals("ASSIGNED", o.get("status").asText());
        assertNotNull(o.get("assignedAt").asText());
        assertEquals(1, o.get("droneId").asInt());
        assertEquals("DRN-001", o.get("droneCode").asText());
        assertEquals("LOADING", o.get("droneStatus").asText());
        assertEquals(taskId, o.get("taskId").asLong());
        assertEquals("LOADING", o.get("taskStatus").asText());
        assertEquals("DRN-001", o.get("drone").get("code").asText());
        assertEquals("LOADING", o.get("drone").get("status").asText());
        assertNumber(o.get("drone").get("batteryPercent"), 92.0);
        assertEquals(1, o.get("task").get("droneId").asInt());
        assertEquals("LOADING", o.get("task").get("status").asText());
        assertFalse(o.get("availableActions").get("dispatch").asBoolean());
        assertTrue(o.get("availableActions").get("exception").asBoolean());
        assertEquals(List.of("START_DELIVERY"), texts(o.get("availableActions").get("advanceEvents")));
        assertFalse(get("/orders/4", c2).get("availableActions").get("dispatch").asBoolean());
        assertTrue(get("/orders/4", c2).get("availableActions").get("cancel").asBoolean());
        assertFalse(get("/orders/4", c2).get("availableActions").get("confirmReceipt").asBoolean());
        assertEquals(0, get("/orders/4", c2).get("availableActions").get("advanceEvents").size());

        // 数据库一致性
        assertEquals("ASSIGNED", dbString("SELECT status FROM orders WHERE id=4"));
        Map<String, Object> task = jdbc.queryForMap("SELECT * FROM delivery_task WHERE id=?", taskId);
        assertEquals(4L, ((Number) task.get("order_id")).longValue());
        assertEquals(1L, ((Number) task.get("drone_id")).longValue());
        assertEquals(1L, ((Number) task.get("nest_id")).longValue());
        assertEquals("LOADING", task.get("status"));
        Map<String, Object> drone = jdbc.queryForMap("SELECT * FROM drone WHERE id=1");
        assertEquals("LOADING", drone.get("status"));
        assertEquals(taskId, ((Number) drone.get("current_task_id")).longValue());
        assertEquals(830, ((Number) drone.get("current_load_grams")).intValue());
        assertEquals(92.0, ((Number) drone.get("battery_percent")).doubleValue(), 0.001);
        assertEquals("LOADING", get("/admin/drones/1", admin).get("currentTaskStatus").asText());
        assertEquals("东区起飞点", get("/admin/drones/1", admin).get("nestName").asText());

        JsonNode fleet = get("/admin/drones?page=1&size=100", admin);
        JsonNode d1 = null;
        for (JsonNode item : fleet.get("items")) {
            if (item.get("id").asInt() == 1) {
                d1 = item;
            }
        }
        assertNotNull(d1);
        assertEquals("LOADING", d1.get("status").asText());
        assertEquals(taskId, d1.get("currentTaskId").asLong());
        assertEquals(4, d1.get("currentOrderId").asInt());
        assertEquals(orderNo4, d1.get("currentOrderNo").asText());
        assertEquals("LOADING", d1.get("currentTaskStatus").asText());
        assertEquals(670, d1.get("remainingPayloadGrams").asInt());

        // 初始轨迹 1–5（停在取餐点）
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        assertEquals("1,2,3,4,5", dbString("SELECT GROUP_CONCAT(seq ORDER BY seq) FROM trace_point WHERE task_id=?", taskId));
        assertEquals("NEST", dbString("SELECT point_type FROM trace_point WHERE task_id=? AND seq=1", taskId));
        assertEquals("PICKUP", dbString("SELECT point_type FROM trace_point WHERE task_id=? AND seq=5", taskId));
        assertEquals("东区起飞点", dbString("SELECT label FROM trace_point WHERE task_id=? AND seq=1", taskId));
        assertEquals("云栈轻食·东区店", dbString("SELECT label FROM trace_point WHERE task_id=? AND seq=5", taskId));

        // 三线日志
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='ORDER' AND event='ORDER_DISPATCHED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='TASK' AND event='TASK_CREATED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='DRONE' AND event='DRONE_LOADING'"));

        // 重复派单幂等
        JsonNode again = post("/admin/dispatch/orders/4/auto", admin, map());
        assertTrue(again.get("success").asBoolean());
        assertTrue(again.get("idempotent").asBoolean());
        assertEquals(taskId, again.get("taskId").asLong());
        assertEquals("DRN-001", again.get("droneCode").asText());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM delivery_task WHERE order_id=4"));
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='ORDER_DISPATCHED'"));
        assertEquals(409, fail("GET", "/admin/dispatch/orders/4/candidates", 409, admin, null).status());

        // 追踪初始态
        JsonNode t = get("/orders/4/tracking", c2);
        assertEquals("ASSIGNED", t.get("orderStatus").asText());
        assertEquals("LOADING", t.get("phase").asText());
        assertEquals("待装", t.get("phaseLabel").asText());
        assertEquals(16, t.get("route").size());
        assertEquals(5, t.get("traveled").size());
        assertEquals(31, t.get("progressPercent").asInt());
        assertNumber(t.get("currentPosition").get("x"), 260);
        assertNumber(t.get("currentPosition").get("y"), 430);
        assertEquals("NEST", t.get("route").get(0).get("kind").asText());
        assertEquals("PICKUP", t.get("route").get(4).get("kind").asText());
        assertEquals("DELIVERY", t.get("route").get(10).get("kind").asText());
        assertEquals("NEST", t.get("route").get(15).get("kind").asText());
        assertEquals("DRN-001", t.get("drone").get("code").asText());
        assertEquals("LOADING", t.get("drone").get("status").asText());
        assertEquals(830, t.get("drone").get("currentLoadGrams").asInt());
        assertEquals(1500, t.get("drone").get("maxPayloadGrams").asInt());
        assertEquals("LOADING", t.get("task").get("status").asText());
        assertEquals("DRN-001", t.get("task").get("droneCode").asText());
        assertEquals("东区起飞点", t.get("task").get("nestName").asText());
        assertEquals(List.of("START_DELIVERY"), texts(t.get("allowedEvents")));
        assertTrue(t.get("estimatedMinutesRemaining").asInt() > 0);
        assertEquals(10, t.get("standardSpeed").asInt());
        assertNotNull(t.get("estimatedArrivalAt").asText());
        assertEquals(NOTICE, t.get("simulationNotice").asText());
        assertEquals("ORDER_DISPATCHED", t.get("timeline").get(t.get("timeline").size() - 1).get("event").asText());

        // 缓存：读详情/无人机/看板后写入 Redis；状态推进提交后失效
        get("/orders/4", admin);
        get("/orders/4/tracking", admin);
        get("/admin/drones/1", admin);
        get("/admin/dashboard/overview", admin);
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:order:detail:4")));
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:drone:realtime:1")));
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:dashboard:overview")));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:lock:dispatch:order:4")));

        JsonNode advanced = post("/admin/orders/4/delivery/advance", admin, map("event", "START_DELIVERY"));
        assertEquals("DELIVERING", advanced.get("status").asText());
        // 事务提交后 drone:realtime / dashboard 缓存被清除；订单详情缓存已失效，随后由本次响应读取重新回填为最新状态
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:drone:realtime:1")));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:dashboard:overview")));
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:order:detail:4")));
        String cachedAfterAdvance = stringRedisTemplate.opsForValue().get("winggo:order:detail:4");
        assertNotNull(cachedAfterAdvance);
        assertTrue(cachedAfterAdvance.contains("\"status\":\"DELIVERING\""), "回填的订单详情应为最新状态");
        // 缓存失效后读到的是最新状态（不返回陈迹）
        assertEquals("DELIVERING", get("/orders/4", admin).get("status").asText());
        assertEquals("DELIVERING", get("/orders/4/tracking", c2).get("orderStatus").asText());
    }

    @Test
    @DisplayName("人工选机：选 eligible DRN-002 成功；再次派单幂等返回原任务；已派订单 60001")
    void manualAssignEligibleAndIdempotent() {
        String admin = login("admin");
        String c1 = login("customer1");

        assertEquals(60006, fail("POST", "/admin/dispatch/orders/4/assign", 404, admin, map("droneId", 99999)).code());
        assertEquals(60001, fail("POST", "/admin/dispatch/orders/1/assign", 409, admin, map("droneId", 1)).code());
        assertEquals(60001, fail("POST", "/admin/dispatch/orders/1/auto", 409, admin, map()).code());
        assertEquals(50000, fail("POST", "/admin/dispatch/orders/99999/auto", 404, admin, map()).code());
        assertEquals(30002, fail("POST", "/admin/dispatch/orders/3/assign", 403, c1, map("droneId", 1)).code());

        JsonNode r = post("/admin/dispatch/orders/3/assign", admin, map("droneId", 2));
        assertTrue(r.get("success").asBoolean());
        assertFalse(r.get("idempotent").asBoolean());
        assertEquals("DRN-002", r.get("droneCode").asText());
        assertEquals(2, r.get("droneId").asInt());
        long taskId = r.get("taskId").asLong();
        assertEquals("ASSIGNED", get("/orders/3", admin).get("status").asText());
        assertEquals("LOADING", get("/admin/drones/2", admin).get("status").asText());
        assertEquals("STANDBY", get("/admin/drones/1", admin).get("status").asText());
        assertEquals(650, dbLong("SELECT current_load_grams FROM drone WHERE id=2"));
        assertEquals(2, dbLong("SELECT nest_id FROM delivery_task WHERE id=?", taskId));
        // 使用机巢 2 坐标生成路线（首点 850,350）
        assertEquals(850.0, jdbc.queryForObject("SELECT x FROM trace_point WHERE task_id=? AND seq=1", Double.class, taskId), 0.001);
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));

        // 再次人工/自动派单 → 幂等原任务（即使指定了别的无人机）
        JsonNode again = post("/admin/dispatch/orders/3/assign", admin, map("droneId", 1));
        assertTrue(again.get("idempotent").asBoolean());
        assertEquals(taskId, again.get("taskId").asLong());
        assertEquals("DRN-002", again.get("droneCode").asText());
        JsonNode autoAgain = post("/admin/dispatch/orders/3/auto", admin, map());
        assertTrue(autoAgain.get("idempotent").asBoolean());
        assertEquals(taskId, autoAgain.get("taskId").asLong());
        assertEquals("STANDBY", get("/admin/drones/1", admin).get("status").asText());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM delivery_task WHERE order_id=3"));
    }

    @Test
    @DisplayName("非法推进：非法事件 10001、跳级/重复 80001、无活跃任务 80003、非管理员 30002，状态不重复扣电/写轨迹")
    void advanceInvalidAndRepeated() {
        String admin = login("admin");
        String c1 = login("customer1");
        long taskId = post("/admin/dispatch/orders/3/auto", admin, map()).get("taskId").asLong();

        assertEquals(10001, fail("POST", "/admin/orders/3/delivery/advance", 400, admin, map("event", "NOT_EVENT")).code());
        assertEquals(10001, fail("POST", "/admin/orders/3/delivery/advance", 400, admin, map()).code());
        assertEquals(10001, fail("POST", "/admin/orders/3/delivery/advance", 400, admin,
                map("event", "START_DELIVERY", "remark", "x".repeat(201))).code());
        Api skip = fail("POST", "/admin/orders/3/delivery/advance", 409, admin, map("event", "BEGIN_LANDING"));
        assertEquals(80001, skip.code());
        assertEquals("ASSIGNED", get("/orders/3", admin).get("status").asText());
        assertEquals("LOADING", get("/admin/drones/1", admin).get("status").asText());
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        assertEquals(92.0, dbNumber("SELECT battery_percent FROM drone WHERE id=1"), 0.001);

        assertEquals(30002, fail("POST", "/admin/orders/3/delivery/advance", 403, c1, map("event", "START_DELIVERY")).code());
        assertEquals(30002, fail("POST", "/admin/orders/3/delivery/advance", 403, login("merchant1"), map("event", "START_DELIVERY")).code());
        assertEquals(50000, fail("POST", "/admin/orders/99999/delivery/advance", 404, admin, map("event", "START_DELIVERY")).code());
        assertEquals(80003, fail("POST", "/admin/orders/1/delivery/advance", 409, admin, map("event", "START_DELIVERY")).code());
        assertEquals(80003, fail("POST", "/admin/orders/10/delivery/advance", 409, admin, map("event", "START_DELIVERY")).code());

        assertEquals("DELIVERING", post("/admin/orders/3/delivery/advance", admin, map("event", "START_DELIVERY")).get("status").asText());
        assertEquals(80001, fail("POST", "/admin/orders/3/delivery/advance", 409, admin, map("event", "START_DELIVERY")).code());
        assertEquals(80001, fail("POST", "/admin/orders/3/delivery/advance", 409, admin, map("event", "CONFIRM_DELIVERED")).code());
        assertEquals(80001, fail("POST", "/admin/orders/3/delivery/advance", 409, admin, map("event", "COMPLETE_CHARGING")).code());
        // 未重复扣电 / 未重复写轨迹
        assertEquals(74.4, dbNumber("SELECT battery_percent FROM drone WHERE id=1"), 0.001);
        assertEquals(9, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=3 AND event='DELIVERY_STARTED'"));
    }

    @Test
    @DisplayName("全链路（订单4：机巢1→取餐260,430→收货320,760）：电量 77.9/76.4/65.7/100；轨迹 5/9/11/16；三线日志")
    void fullLifecycleBatteryTraceLogs() {
        String admin = login("admin");
        String c2 = login("customer2");

        long taskId = post("/admin/dispatch/orders/4/auto", admin, map()).get("taskId").asLong();

        // ----- START_DELIVERY：三线 DELIVERING，轨迹 9/16，扣起飞+去程 -----
        JsonNode started = post("/admin/orders/4/delivery/advance", admin, map("event", "START_DELIVERY", "remark", "开始起飞"));
        assertEquals("DELIVERING", started.get("status").asText());
        assertNotNull(started.get("deliveringAt").asText());
        assertEquals("DELIVERING", started.get("droneStatus").asText());
        assertEquals("DELIVERING", started.get("taskStatus").asText());
        assertEquals("DELIVERING", dbString("SELECT status FROM delivery_task WHERE id=?", taskId));
        assertNotNull(dbString("SELECT started_at FROM delivery_task WHERE id=?", taskId));
        // 订单 4：起飞+去程 delta = 2 + 2.5*(148.660687+335.410165)/100 = 14.1018 → 92-14.1018 = 77.8982 → 77.9
        assertEquals(77.9, dbNumber("SELECT battery_percent FROM drone WHERE id=1"), 0.001);
        assertEquals(830, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));
        assertEquals(9, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        assertEquals("6,7,8,9", dbString("SELECT GROUP_CONCAT(seq ORDER BY seq) FROM trace_point WHERE task_id=? AND seq>=6", taskId));

        JsonNode t = get("/orders/4/tracking", c2);
        assertEquals("DELIVERING", t.get("orderStatus").asText());
        assertEquals("DELIVERING", t.get("phase").asText());
        assertEquals(9, t.get("traveled").size());
        assertEquals(56, t.get("progressPercent").asInt());
        // 去程第 4 个新点：取餐(260,430)→收货(320,760) 6 等分 → (300,650)
        assertNumber(t.get("currentPosition").get("x"), 300);
        assertNumber(t.get("currentPosition").get("y"), 650);
        assertNumber(t.get("drone").get("batteryPercent"), 77.9);
        assertEquals("DELIVERING", t.get("drone").get("status").asText());
        assertEquals(List.of("BEGIN_LANDING"), texts(t.get("allowedEvents")));
        assertTrue(t.get("estimatedMinutesRemaining").asInt() > 0);
        assertEquals(10, t.get("standardSpeed").asInt());
        assertNotNull(t.get("estimatedArrivalAt").asText());
        List<String> events = new ArrayList<>();
        for (JsonNode e : t.get("timeline")) {
            events.add(e.get("event").asText());
        }
        assertTrue(events.contains("ORDER_DISPATCHED") && events.contains("DELIVERY_STARTED"), events.toString());
        assertTrue(events.indexOf("DELIVERY_STARTED") > events.indexOf("ORDER_DISPATCHED"));
        assertEquals("开始起飞", t.get("timeline").get(t.get("timeline").size() - 1).get("remark").asText());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='ORDER' AND event='DELIVERY_STARTED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='TASK' AND event='TASK_DELIVERING'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='DRONE' AND event='DRONE_DELIVERING'"));

        // ----- BEGIN_LANDING：无人机/任务 LANDING，订单仍 DELIVERING，轨迹 11/16，再扣 landing -----
        JsonNode landing = post("/admin/orders/4/delivery/advance", admin, map("event", "BEGIN_LANDING"));
        assertEquals("DELIVERING", landing.get("status").asText());
        assertEquals("LANDING", landing.get("droneStatus").asText());
        assertEquals("LANDING", landing.get("taskStatus").asText());
        // 77.9 - 1.5 = 76.4
        assertEquals(76.4, dbNumber("SELECT battery_percent FROM drone WHERE id=1"), 0.001);
        assertEquals(11, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        t = get("/orders/4/tracking", c2);
        assertEquals("DELIVERING", t.get("orderStatus").asText());
        assertEquals("LANDING", t.get("phase").asText());
        assertEquals(11, t.get("traveled").size());
        assertEquals(69, t.get("progressPercent").asInt());
        assertNumber(t.get("currentPosition").get("x"), 320);
        assertNumber(t.get("currentPosition").get("y"), 760);
        assertEquals(List.of("CONFIRM_DELIVERED"), texts(t.get("allowedEvents")));
        assertTrue(t.get("estimatedMinutesRemaining").asInt() > 0);
        assertEquals(10, t.get("standardSpeed").asInt());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='DRONE_LANDING'"));
        assertEquals(0, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='ORDER' AND event='TASK_LANDING'"));

        // ----- CONFIRM_DELIVERED：订单 DELIVERED，无人机/任务 RETURNING，载重清零，轨迹不追加 -----
        JsonNode delivered = post("/admin/orders/4/delivery/advance", admin, map("event", "CONFIRM_DELIVERED"));
        assertEquals("DELIVERED", delivered.get("status").asText());
        assertNotNull(delivered.get("deliveredAt").asText());
        assertEquals("RETURNING", delivered.get("droneStatus").asText());
        assertEquals("RETURNING", delivered.get("taskStatus").asText());
        assertNotNull(delivered.get("task").get("deliveredAt").asText());
        assertEquals(0, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));
        assertEquals(taskId, dbLong("SELECT current_task_id FROM drone WHERE id=1"));
        assertEquals(11, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        t = get("/orders/4/tracking", c2);
        assertEquals("DELIVERED", t.get("orderStatus").asText());
        assertEquals("RETURNING", t.get("phase").asText());
        assertEquals("返航中", t.get("phaseLabel").asText());
        assertEquals(11, t.get("traveled").size());
        assertEquals(69, t.get("progressPercent").asInt());
        assertEquals(0, t.get("drone").get("currentLoadGrams").asInt());
        assertEquals(List.of("CONFIRM_RETURNED"), texts(t.get("allowedEvents")));
        assertTrue(t.get("estimatedMinutesRemaining").isNull());
        assertTrue(get("/orders/4", c2).get("availableActions").get("confirmReceipt").asBoolean());
        // DELIVERED 已不属于可登记异常阶段（仅 READY/ASSIGNED/未起飞的 LOADING/配送中）
        assertFalse(get("/orders/4", admin).get("availableActions").get("exception").asBoolean());
        assertEquals(List.of("CONFIRM_RETURNED"), texts(get("/orders/4", admin).get("availableActions").get("advanceEvents")));

        // ----- 消费者确认收货：DELIVERED → COMPLETED（与返航/充电并行） -----
        JsonNode confirmed = post("/orders/4/confirm", c2, null);
        assertEquals("COMPLETED", confirmed.get("status").asText());
        assertNotNull(confirmed.get("completedAt").asText());
        assertEquals("RETURNING", confirmed.get("taskStatus").asText());
        assertTrue(confirmed.get("availableActions").get("review").asBoolean());
        assertFalse(confirmed.get("availableActions").get("confirmReceipt").asBoolean());
        assertFalse(confirmed.get("availableActions").get("cancel").asBoolean());
        assertEquals(List.of("CONFIRM_RETURNED"), texts(get("/orders/4", admin).get("availableActions").get("advanceEvents")));

        // ----- CONFIRM_RETURNED：CHARGING，轨迹 16/16，电量 65.7，订单已 COMPLETED 仍可推进 -----
        JsonNode charging = post("/admin/orders/4/delivery/advance", admin, map("event", "CONFIRM_RETURNED"));
        assertEquals("COMPLETED", charging.get("status").asText());
        assertEquals("CHARGING", charging.get("droneStatus").asText());
        assertEquals("CHARGING", charging.get("taskStatus").asText());
        assertNotNull(charging.get("task").get("returnedAt").asText());
        // 返航 delta = 2.5*429.4182/100 = 10.7355 → 76.4 - 10.7355 = 65.6645 → 65.7
        assertEquals(65.7, dbNumber("SELECT battery_percent FROM drone WHERE id=1"), 0.001);
        assertEquals(16, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        assertEquals("1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16",
                dbString("SELECT GROUP_CONCAT(seq ORDER BY seq) FROM trace_point WHERE task_id=?", taskId));
        t = get("/orders/4/tracking", c2);
        assertEquals("CHARGING", t.get("phase").asText());
        assertEquals(16, t.get("traveled").size());
        assertEquals(100, t.get("progressPercent").asInt());
        assertNumber(t.get("currentPosition").get("x"), 120);
        assertNumber(t.get("currentPosition").get("y"), 380);
        assertNumber(t.get("drone").get("batteryPercent"), 65.7);
        assertEquals(List.of("COMPLETE_CHARGING"), texts(t.get("allowedEvents")));
        assertTrue(t.get("estimatedMinutesRemaining").isNull());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='DRONE' AND event='DRONE_CHARGING'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='TASK' AND event='TASK_CHARGING'"));

        // ----- COMPLETE_CHARGING：无人机 STANDBY 电量 100、清空任务/载重；任务 COMPLETED -----
        JsonNode done = post("/admin/orders/4/delivery/advance", admin, map("event", "COMPLETE_CHARGING"));
        assertEquals("COMPLETED", done.get("status").asText());
        assertEquals("STANDBY", done.get("droneStatus").asText());
        assertEquals("COMPLETED", done.get("taskStatus").asText());
        assertNotNull(done.get("task").get("completedAt").asText());
        assertNumber(done.get("drone").get("batteryPercent"), 100.0);
        assertEquals(100.0, dbNumber("SELECT battery_percent FROM drone WHERE id=1"), 0.001);
        assertEquals(0, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));
        assertTrue(jdbc.queryForObject("SELECT current_task_id FROM drone WHERE id=1", Long.class) == null);
        assertEquals("STANDBY", dbString("SELECT status FROM drone WHERE id=1"));
        assertEquals("COMPLETED", dbString("SELECT status FROM delivery_task WHERE id=?", taskId));
        assertNotNull(dbString("SELECT completed_at FROM delivery_task WHERE id=?", taskId));

        t = get("/orders/4/tracking", c2);
        assertEquals("COMPLETED", t.get("orderStatus").asText());
        assertEquals("COMPLETED", t.get("phase").asText());
        assertEquals("已完成", t.get("phaseLabel").asText());
        assertEquals(16, t.get("traveled").size());
        assertEquals(100, t.get("progressPercent").asInt());
        assertTrue(t.get("estimatedMinutesRemaining").isNull());
        assertTrue(t.get("estimatedArrivalAt").isNull());
        assertEquals(0, t.get("allowedEvents").size());
        assertEquals("STANDBY", t.get("drone").get("status").asText());
        assertEquals("COMPLETED", t.get("task").get("status").asText());

        JsonNode finalDetail = get("/orders/4", admin);
        assertEquals(0, finalDetail.get("availableActions").get("advanceEvents").size());
        assertFalse(finalDetail.get("availableActions").get("dispatch").asBoolean());
        assertFalse(finalDetail.get("availableActions").get("exception").asBoolean());
        assertFalse(finalDetail.get("availableActions").get("cancel").asBoolean());
        // 终态再推进被拒，且无重复日志/轨迹
        Api afterDone = fail("POST", "/admin/orders/4/delivery/advance", 409, admin, map("event", "COMPLETE_CHARGING"));
        assertTrue(List.of(80001, 80002, 80003).contains(afterDone.code()));
        assertEquals(16, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='TASK' AND event='TASK_COMPLETED'"));
        // 三线日志各阶段数量
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='ORDER_DISPATCHED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='DELIVERY_STARTED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='ORDER_DELIVERED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='ORDER_CONFIRMED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='TASK_LANDING'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='DRONE_RETURNING'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='DRONE_STANDBY'"));
        // 机队回到待命，进行中队列不再包含订单 4
        JsonNode drone1 = get("/admin/drones/1", admin);
        assertEquals("STANDBY", drone1.get("status").asText());
        assertTrue(drone1.get("currentTaskId").isNull());
        assertTrue(drone1.get("currentOrderId").isNull());
        assertNumber(drone1.get("batteryPercent"), 100.0);
        List<Integer> activeIds = new ArrayList<>();
        for (JsonNode item : get("/admin/dispatch/active", admin)) {
            activeIds.add(item.get("id").asInt());
        }
        assertFalse(activeIds.contains(4));
        assertTrue(activeIds.contains(7) && activeIds.contains(8));
    }

    @Test
    @DisplayName("取消释放：已派单未起飞取消 → 订单/任务 CANCELLED、DRN-001 回 STANDBY 清空任务/载重、轨迹与日志正确；释放后可再派")
    void cancelAssignedReleasesResources() {
        String admin = login("admin");
        String c2 = login("customer2");
        String c1 = login("customer1");
        String m1 = login("merchant1");
        long taskId = post("/admin/dispatch/orders/4/auto", admin, map()).get("taskId").asLong();
        long traceBefore = dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId);

        assertEquals(30001, fail("POST", "/orders/4/cancel", 403, c1, map("reason", "不是我的订单")).code());
        assertEquals(30002, fail("POST", "/orders/4/cancel", 403, m1, map("reason", "商家不能取消")).code());
        assertEquals(10001, fail("POST", "/orders/4/cancel", 400, c2, map("reason", "x".repeat(201))).code());

        JsonNode canceled = post("/orders/4/cancel", c2, map("reason", "临时有事，起飞前取消"));
        assertEquals("CANCELLED", canceled.get("status").asText());
        assertEquals("临时有事，起飞前取消", canceled.get("cancelReason").asText());
        assertNotNull(canceled.get("cancelledAt").asText());
        assertTrue(canceled.get("refundNo").asText().startsWith("REFUND-"));
        assertEquals("CANCELLED", canceled.get("taskStatus").asText());
        assertEquals("STANDBY", canceled.get("droneStatus").asText());
        assertFalse(canceled.get("availableActions").get("cancel").asBoolean());
        assertEquals("CANCELLED", dbString("SELECT status FROM delivery_task WHERE id=?", taskId));
        assertNotNull(dbString("SELECT cancelled_at FROM delivery_task WHERE id=?", taskId));
        assertEquals("CANCELLED", dbString("SELECT status FROM orders WHERE id=4"));
        assertEquals("STANDBY", dbString("SELECT status FROM drone WHERE id=1"));
        assertEquals(0, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));
        assertTrue(jdbc.queryForObject("SELECT current_task_id FROM drone WHERE id=1", Long.class) == null);
        assertEquals(92.0, dbNumber("SELECT battery_percent FROM drone WHERE id=1"), 0.001);
        // 轨迹不删除也不追加（保留已走 5 点）
        assertEquals(traceBefore, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));

        JsonNode t = get("/orders/4/tracking", c2);
        assertEquals("CANCELLED", t.get("orderStatus").asText());
        assertEquals("CANCELLED", t.get("task").get("status").asText());
        assertEquals("STANDBY", t.get("drone").get("status").asText());
        assertEquals(0, t.get("allowedEvents").size());
        assertEquals("CANCELLED", t.get("phase").asText());
        assertTrue(t.get("estimatedMinutesRemaining").isNull());
        assertTrue(t.get("estimatedArrivalAt").isNull());
        assertEquals(5, t.get("traveled").size());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='ORDER' AND event='ORDER_CANCELLED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='TASK' AND event='TASK_CANCELLED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND resource_type='DRONE' AND event='DRONE_STANDBY'"));

        // 不可重复取消/推进
        assertEquals(50006, fail("POST", "/orders/4/cancel", 409, c2, map("reason", "再次取消")).code());
        Api adv = fail("POST", "/admin/orders/4/delivery/advance", 409, admin, map("event", "START_DELIVERY"));
        assertTrue(List.of(80001, 80003).contains(adv.code()));

        // 释放后的 DRN-001 可立即被订单 3 派单使用
        JsonNode r3 = post("/admin/dispatch/orders/3/auto", admin, map());
        assertEquals("DRN-001", r3.get("droneCode").asText());
        assertNotEquals(taskId, r3.get("taskId").asLong());
        assertEquals("LOADING", get("/admin/drones/1", admin).get("status").asText());
        assertEquals(650, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));

        // 管理员/消费者取消其它状态：READY(5)、ACCEPTED(2)、WAIT_ACCEPT(1)
        JsonNode c5 = post("/orders/5/cancel", admin, map("reason", "管理员取消待派单"));
        assertEquals("CANCELLED", c5.get("status").asText());
        assertTrue(c5.get("refundNo").asText().startsWith("REFUND-"));
        assertEquals("ADMIN", c5.get("timeline").get(c5.get("timeline").size() - 1).get("operatorRole").asText());
        JsonNode c2Order = post("/orders/2/cancel", c2, map("reason", "不想要了"));
        assertEquals("CANCELLED", c2Order.get("status").asText());
        assertEquals("CUSTOMER", c2Order.get("timeline").get(c2Order.get("timeline").size() - 1).get("operatorRole").asText());
        JsonNode c1Order = post("/orders/1/cancel", c1, map());
        assertEquals("CANCELLED", c1Order.get("status").asText());
        assertNotNull(c1Order.get("cancelReason").asText());
        assertEquals(50006, fail("POST", "/orders/1/cancel", 409, c1, map()).code());
        // 不存在订单
        assertEquals(50000, fail("POST", "/orders/99999/cancel", 404, admin, map()).code());
    }

    @Test
    @DisplayName("起飞后禁止普通取消：DELIVERING 及之后 50006，状态/电量/轨迹不变")
    void cancelNotAllowedAfterStart() {
        String admin = login("admin");
        String c2 = login("customer2");
        long taskId = post("/admin/dispatch/orders/4/auto", admin, map()).get("taskId").asLong();
        post("/admin/orders/4/delivery/advance", admin, map("event", "START_DELIVERY"));
        double battery = dbNumber("SELECT battery_percent FROM drone WHERE id=1");

        assertEquals(50006, fail("POST", "/orders/4/cancel", 409, c2, map("reason", "想取消")).code());
        assertEquals(50006, fail("POST", "/orders/4/cancel", 409, admin, map("reason", "管理员也不行")).code());
        assertEquals("DELIVERING", dbString("SELECT status FROM orders WHERE id=4"));
        assertEquals("DELIVERING", dbString("SELECT status FROM drone WHERE id=1"));
        assertEquals("DELIVERING", dbString("SELECT status FROM delivery_task WHERE id=?", taskId));
        assertEquals(battery, dbNumber("SELECT battery_percent FROM drone WHERE id=1"), 0.001);
        assertEquals(9, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        assertEquals(0, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='ORDER_CANCELLED'"));

        // 送达后/完成后也不可取消
        post("/admin/orders/4/delivery/advance", admin, map("event", "BEGIN_LANDING"));
        post("/admin/orders/4/delivery/advance", admin, map("event", "CONFIRM_DELIVERED"));
        assertEquals(50006, fail("POST", "/orders/4/cancel", 409, c2, map()).code());
        post("/orders/4/confirm", c2, null);
        assertEquals(50006, fail("POST", "/orders/4/cancel", 409, c2, map()).code());
        assertEquals(50006, fail("POST", "/orders/4/cancel", 409, admin, map()).code());
    }

    @Test
    @DisplayName("READY 阶段异常：登记→可恢复→REOPEN→再次异常→CLOSE 取消退款；非法状态 50007、无异常 50008")
    void exceptionReadyReopenAndClose() {
        String admin = login("admin");
        String c1 = login("customer1");

        assertEquals(30002, fail("POST", "/admin/orders/3/exception", 403, c1, map("reason", "越权")).code());
        assertEquals(10001, fail("POST", "/admin/orders/3/exception", 400, admin, map()).code());
        assertEquals(10001, fail("POST", "/admin/orders/3/exception", 400, admin, map("reason", " ")).code());
        assertEquals(10001, fail("POST", "/admin/orders/3/exception", 400, admin, map("reason", "x".repeat(201))).code());
        for (long oid : new long[]{1, 2, 8, 10, 11}) {
            assertEquals(50007, fail("POST", "/admin/orders/" + oid + "/exception", 409, admin,
                    map("reason", "不可登记")).code(), "order " + oid);
        }
        assertEquals(50000, fail("POST", "/admin/orders/99999/exception", 404, admin, map("reason", "x")).code());
        assertEquals(50000, fail("POST", "/admin/orders/99999/exception/resolve", 404, admin,
                map("decision", "CLOSE")).code());
        assertEquals(10001, fail("POST", "/admin/orders/3/exception/resolve", 400, admin, map("decision", "MAYBE")).code());
        assertEquals(10001, fail("POST", "/admin/orders/3/exception/resolve", 400, admin, map()).code());
        assertEquals(50008, fail("POST", "/admin/orders/3/exception/resolve", 409, admin, map("decision", "CLOSE")).code());

        JsonNode o = post("/admin/orders/3/exception", admin, map("reason", "README 阶段设备告警"));
        assertEquals("EXCEPTION", o.get("status").asText());
        assertEquals("README 阶段设备告警", o.get("exceptionReason").asText());
        assertNotNull(o.get("exceptionAt").asText());
        assertTrue(o.get("exceptionRecoverable").asBoolean());
        assertTrue(o.get("taskId").isNull());
        assertTrue(o.get("droneStatus").isNull());
        assertEquals(List.of("CLOSE", "REOPEN"), texts(o.get("availableActions").get("resolveException")));
        assertFalse(o.get("availableActions").get("exception").asBoolean());
        Map<String, Object> ex = jdbc.queryForMap("SELECT * FROM delivery_exception WHERE order_id=3 AND status='OPEN'");
        assertEquals("READY", ex.get("stage"));
        assertEquals(1, intOf(ex.get("recoverable")));
        assertEquals(1, dbLong("SELECT exception_recoverable FROM orders WHERE id=3"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=3 AND resource_type='ORDER' AND event='ORDER_EXCEPTION'"));
        assertEquals(50007, fail("POST", "/admin/orders/3/exception", 409, admin, map("reason", "重复登记")).code());

        // REOPEN → READY，异常记录 REOPENED，清空异常原因/可恢复标记
        JsonNode reopened = post("/admin/orders/3/exception/resolve", admin, map("decision", "REOPEN", "remark", "检查后恢复"));
        assertEquals("READY", reopened.get("status").asText());
        assertTrue(reopened.get("exceptionReason").isNull());
        assertFalse(reopened.get("exceptionRecoverable").asBoolean());
        assertEquals(0, reopened.get("availableActions").get("resolveException").size());
        assertEquals("REOPENED", dbString("SELECT status FROM delivery_exception WHERE order_id=3 ORDER BY id DESC LIMIT 1"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM delivery_exception WHERE order_id=3"));
        assertEquals("ORDER_REOPENED", reopened.get("timeline").get(reopened.get("timeline").size() - 1).get("event").asText());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=3 AND event='ORDER_REOPENED'"));
        assertEquals(50008, fail("POST", "/admin/orders/3/exception/resolve", 409, admin, map("decision", "CLOSE")).code());

        // 再次异常 → CLOSE
        JsonNode again = post("/admin/orders/3/exception", admin, map("reason", "再次异常"));
        assertEquals("EXCEPTION", again.get("status").asText());
        assertEquals(2, dbLong("SELECT COUNT(*) FROM delivery_exception WHERE order_id=3"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM delivery_exception WHERE order_id=3 AND status='OPEN'"));
        JsonNode closed = post("/admin/orders/3/exception/resolve", admin, map("decision", "CLOSE", "remark", "关闭并模拟退款"));
        assertEquals("CANCELLED", closed.get("status").asText());
        assertEquals("EXCEPTION_CLOSED", closed.get("timeline").get(closed.get("timeline").size() - 1).get("event").asText());
        assertTrue(closed.get("refundNo").asText().startsWith("REFUND-"));
        assertNotNull(closed.get("cancelledAt").asText());
        assertTrue(closed.get("cancelReason").asText().contains("异常关闭"));
        assertTrue(closed.get("cancelReason").asText().contains("关闭并模拟退款"));
        assertEquals("再次异常", closed.get("exceptionReason").asText());
        assertFalse(closed.get("exceptionRecoverable").asBoolean());
        assertEquals(0, closed.get("availableActions").get("resolveException").size());
        Map<String, Object> closedEx = jdbc.queryForMap("SELECT * FROM delivery_exception WHERE order_id=3 ORDER BY id DESC LIMIT 1");
        assertEquals("CLOSED", closedEx.get("status"));
        assertEquals("关闭并模拟退款", closedEx.get("resolution"));
        assertNotNull(closedEx.get("resolved_at"));
        assertEquals(1L, ((Number) closedEx.get("resolved_by")).longValue());
        assertEquals(50008, fail("POST", "/admin/orders/3/exception/resolve", 409, admin, map("decision", "CLOSE")).code());
        assertEquals(50008, fail("POST", "/admin/orders/3/exception/resolve", 409, admin, map("decision", "REOPEN")).code());
        assertEquals(50006, fail("POST", "/orders/3/cancel", 409, c1, map()).code());

        // 种子订单 11（READY 阶段异常可恢复）：REOPEN 后可取消
        JsonNode o11 = post("/admin/orders/11/exception/resolve", admin, map("decision", "REOPEN", "remark", "恢复"));
        assertEquals("READY", o11.get("status").asText());
        assertEquals(50008, fail("POST", "/admin/orders/11/exception/resolve", 409, admin, map("decision", "CLOSE")).code());
        JsonNode c11 = post("/orders/11/cancel", c1, map("reason", "恢复后不再需要"));
        assertEquals("CANCELLED", c11.get("status").asText());
    }

    @Test
    @DisplayName("LOADING 阶段异常：订单/任务 EXCEPTION、无人机释放；REOPEN 取消原任务并可重派新任务；空中异常→RETURNING、REOPEN 50009、CLOSE 回收")
    void exceptionAssignedReopenAndDeliveringClose() {
        String admin = login("admin");
        String c2 = login("customer2");
        long t1 = post("/admin/dispatch/orders/3/auto", admin, map()).get("taskId").asLong();
        assertEquals("LOADING", get("/admin/drones/1", admin).get("status").asText());

        JsonNode ex1 = post("/admin/orders/3/exception", admin, map("reason", "起飞前设备告警"));
        assertEquals("EXCEPTION", ex1.get("status").asText());
        assertTrue(ex1.get("exceptionRecoverable").asBoolean());
        assertEquals("STANDBY", ex1.get("droneStatus").asText());
        assertEquals("EXCEPTION", ex1.get("taskStatus").asText());
        assertEquals(List.of("CLOSE", "REOPEN"), texts(ex1.get("availableActions").get("resolveException")));
        assertEquals("EXCEPTION", dbString("SELECT status FROM delivery_task WHERE id=?", t1));
        assertEquals("起飞前设备告警", dbString("SELECT exception_reason FROM delivery_task WHERE id=?", t1));
        assertEquals("STANDBY", dbString("SELECT status FROM drone WHERE id=1"));
        assertTrue(jdbc.queryForObject("SELECT current_task_id FROM drone WHERE id=1", Long.class) == null);
        assertEquals(0, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));
        Map<String, Object> exRow = jdbc.queryForMap("SELECT * FROM delivery_exception WHERE order_id=3 AND status='OPEN'");
        assertEquals("ASSIGNED", exRow.get("stage"));
        assertEquals(1, intOf(exRow.get("recoverable")));
        assertEquals(t1, ((Number) exRow.get("task_id")).longValue());
        assertEquals(1L, ((Number) exRow.get("drone_id")).longValue());
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", t1));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=3 AND resource_type='TASK' AND event='TASK_EXCEPTION'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=3 AND event='ORDER_EXCEPTION'"));

        // REOPEN → READY，原任务 CANCELLED（保留历史），无人机保持 STANDBY
        JsonNode reopened = post("/admin/orders/3/exception/resolve", admin, map("decision", "REOPEN", "remark", "检查后恢复"));
        assertEquals("READY", reopened.get("status").asText());
        assertTrue(reopened.get("exceptionReason").isNull());
        assertFalse(reopened.get("exceptionRecoverable").asBoolean());
        assertEquals("CANCELLED", dbString("SELECT status FROM delivery_task WHERE id=?", t1));
        assertNotNull(dbString("SELECT cancelled_at FROM delivery_task WHERE id=?", t1));
        assertEquals("STANDBY", dbString("SELECT status FROM drone WHERE id=1"));
        assertEquals("REOPENED", dbString("SELECT status FROM delivery_exception WHERE order_id=3 ORDER BY id DESC LIMIT 1"));
        assertEquals("ORDER_REOPENED", reopened.get("timeline").get(reopened.get("timeline").size() - 1).get("event").asText());
        assertEquals("READY", get("/orders/3", admin).get("status").asText());

        // 重新派单生成新任务，可正常起飞
        JsonNode r2 = post("/admin/dispatch/orders/3/auto", admin, map());
        long t2 = r2.get("taskId").asLong();
        assertNotEquals(t1, t2);
        assertEquals("DRN-001", r2.get("droneCode").asText());
        assertEquals("LOADING", get("/admin/drones/1", admin).get("status").asText());
        assertEquals(2, dbLong("SELECT COUNT(*) FROM delivery_task WHERE order_id=3"));
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", t2));
        post("/admin/orders/3/delivery/advance", admin, map("event", "START_DELIVERY"));
        assertEquals("DELIVERING", get("/orders/3", admin).get("status").asText());

        // 配送中异常：订单/任务 EXCEPTION、无人机 RETURNING 安全返航、不可恢复
        JsonNode ex2 = post("/admin/orders/3/exception", admin, map("reason", "航路天气模拟异常"));
        assertEquals("EXCEPTION", ex2.get("status").asText());
        assertFalse(ex2.get("exceptionRecoverable").asBoolean());
        assertEquals("RETURNING", ex2.get("droneStatus").asText());
        assertEquals("EXCEPTION", ex2.get("taskStatus").asText());
        assertEquals(List.of("CLOSE"), texts(ex2.get("availableActions").get("resolveException")));
        assertEquals("RETURNING", dbString("SELECT status FROM drone WHERE id=1"));
        assertEquals(t2, dbLong("SELECT current_task_id FROM drone WHERE id=1"));
        assertEquals("EXCEPTION", dbString("SELECT status FROM delivery_task WHERE id=?", t2));
        Map<String, Object> exRow2 = jdbc.queryForMap("SELECT * FROM delivery_exception WHERE order_id=3 AND status='OPEN'");
        assertEquals("DELIVERING", exRow2.get("stage"));
        assertEquals(0, intOf(exRow2.get("recoverable")));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=3 AND resource_type='DRONE' AND event='DRONE_RETURNING'"));
        assertEquals(2, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=3 AND resource_type='ORDER' AND event='ORDER_EXCEPTION'"));

        Api reopenBad = fail("POST", "/admin/orders/3/exception/resolve", 409, admin, map("decision", "REOPEN"));
        assertEquals(50009, reopenBad.code());
        assertEquals("EXCEPTION", get("/orders/3", admin).get("status").asText());
        assertEquals("RETURNING", dbString("SELECT status FROM drone WHERE id=1"));

        // CLOSE：订单 CANCELLED + 模拟退款、任务 CANCELLED、无人机 STANDBY 清空任务/载重
        JsonNode closed = post("/admin/orders/3/exception/resolve", admin, map("decision", "CLOSE", "remark", "关闭异常并模拟退款"));
        assertEquals("CANCELLED", closed.get("status").asText());
        assertTrue(closed.get("refundNo").asText().startsWith("REFUND-"));
        assertTrue(closed.get("cancelReason").asText().contains("异常关闭"));
        assertEquals("CANCELLED", dbString("SELECT status FROM delivery_task WHERE id=?", t2));
        assertNotNull(dbString("SELECT cancelled_at FROM delivery_task WHERE id=?", t2));
        assertEquals("STANDBY", dbString("SELECT status FROM drone WHERE id=1"));
        assertTrue(jdbc.queryForObject("SELECT current_task_id FROM drone WHERE id=1", Long.class) == null);
        assertEquals(0, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));
        assertEquals("CLOSED", dbString("SELECT status FROM delivery_exception WHERE order_id=3 ORDER BY id DESC LIMIT 1"));
        assertEquals(2, dbLong("SELECT COUNT(*) FROM delivery_exception WHERE order_id=3"));
        JsonNode t = get("/orders/3/tracking", admin);
        assertEquals("CANCELLED", t.get("orderStatus").asText());
        assertEquals("STANDBY", t.get("drone").get("status").asText());
        assertEquals("CANCELLED", t.get("task").get("status").asText());
        assertEquals(0, t.get("allowedEvents").size());
        List<String> evs = new ArrayList<>();
        for (JsonNode e : t.get("timeline")) {
            evs.add(e.get("event").asText());
        }
        assertTrue(evs.contains("ORDER_EXCEPTION") && evs.contains("EXCEPTION_CLOSED"), evs.toString());
        assertEquals("EXCEPTION_CLOSED", evs.get(evs.size() - 1));
        assertEquals(50008, fail("POST", "/admin/orders/3/exception/resolve", 409, admin, map("decision", "CLOSE")).code());
        assertEquals(409, fail("POST", "/admin/orders/3/delivery/advance", 409, admin, map("event", "CONFIRM_RETURNED")).status());

        // LANDING 阶段异常：任务/无人机 LANDING → 异常后无人机 RETURNING，关闭回收 STANDBY
        long t3 = post("/admin/dispatch/orders/4/auto", admin, map()).get("taskId").asLong();
        post("/admin/orders/4/delivery/advance", admin, map("event", "START_DELIVERY"));
        post("/admin/orders/4/delivery/advance", admin, map("event", "BEGIN_LANDING"));
        assertEquals("LANDING", dbString("SELECT status FROM delivery_task WHERE id=?", t3));
        JsonNode ex3 = post("/admin/orders/4/exception", admin, map("reason", "降落阶段异常"));
        assertEquals("EXCEPTION", ex3.get("status").asText());
        assertFalse(ex3.get("exceptionRecoverable").asBoolean());
        assertEquals("RETURNING", ex3.get("droneStatus").asText());
        assertEquals("RETURNING", dbString("SELECT status FROM drone WHERE id=1"));
        assertEquals(50009, fail("POST", "/admin/orders/4/exception/resolve", 409, admin, map("decision", "REOPEN")).code());
        JsonNode closed4 = post("/admin/orders/4/exception/resolve", admin, map("decision", "CLOSE"));
        assertEquals("CANCELLED", closed4.get("status").asText());
        assertEquals("STANDBY", dbString("SELECT status FROM drone WHERE id=1"));
        assertEquals(0, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));
        assertTrue(jdbc.queryForObject("SELECT current_task_id FROM drone WHERE id=1", Long.class) == null);
        assertEquals("CANCELLED", dbString("SELECT status FROM delivery_task WHERE id=?", t3));
        // 顾客视角：取消后不可确认收货
        assertEquals(50001, fail("POST", "/orders/4/confirm", 409, c2, null).code());
    }

    @Test
    @DisplayName("并发同订单自动派单：只生成一个任务；另一请求幂等成功或被明确拒绝，不产生重复扣占")
    void concurrentSameOrderDispatch() throws Exception {
        String admin = login("admin");
        CompletableFuture<Api> f1 = requestAsync("POST", "/admin/dispatch/orders/4/auto", admin, map());
        CompletableFuture<Api> f2 = requestAsync("POST", "/admin/dispatch/orders/4/auto", admin, map());
        CompletableFuture.allOf(f1, f2).join();
        Api a1 = f1.get();
        Api a2 = f2.get();
        List<Api> all = List.of(a1, a2);
        for (Api a : all) {
            assertTrue(a.status() == 200 || a.status() == 409, "异常状态：" + a.status() + " " + a.raw());
        }
        Api freshApi = a1.status() == 200 && !a1.data().get("idempotent").asBoolean() ? a1 : a2;
        Api other = freshApi == a1 ? a2 : a1;
        assertTrue(freshApi.status() == 200 && !freshApi.data().get("idempotent").asBoolean(),
                "应恰有一个非幂等成功：" + a1.raw() + " / " + a2.raw());
        long freshTaskId = freshApi.data().get("taskId").asLong();
        if (other.status() == 200) {
            assertTrue(other.data().get("idempotent").asBoolean());
            assertEquals(freshTaskId, other.data().get("taskId").asLong());
        } else {
            assertTrue(List.of(60002, 60003).contains(other.code()), other.raw());
        }
        assertEquals(1, dbLong("SELECT COUNT(*) FROM delivery_task WHERE order_id=4"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM delivery_task WHERE order_id=4 AND status IN ('LOADING','DELIVERING','LANDING','RETURNING','CHARGING')"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=4 AND event='ORDER_DISPATCHED'"));
        assertEquals("ASSIGNED", dbString("SELECT status FROM orders WHERE id=4"));
        assertEquals("LOADING", dbString("SELECT status FROM drone WHERE id=1"));
        long tid = dbLong("SELECT id FROM delivery_task WHERE order_id=4");
        assertEquals(tid, dbLong("SELECT current_task_id FROM drone WHERE id=1"));
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", tid));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:lock:dispatch:order:4")));
    }

    @Test
    @DisplayName("并发抢同一架机：停用西区机巢后订单 3 与 4 仅 DRN-001 可选，只允许一个成功，另一个 409/60003 或 60002")
    void concurrentTwoOrdersSameDrone() throws Exception {
        String admin = login("admin");
        // 停用西区机巢 2 → DRN-002/004/006 全部不合格；只剩 DRN-001 对订单 3、4 eligible
        JsonNode nest = patch("/admin/nests/2/status", admin, map("status", "DISABLED"));
        assertEquals("DISABLED", nest.get("status").asText());
        assertEquals(0, nest.get("availableDroneCount").asInt());
        JsonNode cl3 = get("/admin/dispatch/orders/3/candidates", admin);
        assertEquals(1, cl3.get("eligibleCount").asInt());
        assertEquals("DRN-001", cl3.get("candidates").get(0).get("droneCode").asText());
        assertEquals(1, get("/admin/dispatch/orders/4/candidates", admin).get("eligibleCount").asInt());

        CompletableFuture<Api> f3 = requestAsync("POST", "/admin/dispatch/orders/3/auto", admin, map());
        CompletableFuture<Api> f4 = requestAsync("POST", "/admin/dispatch/orders/4/auto", admin, map());
        CompletableFuture.allOf(f3, f4).join();
        Api a3 = f3.get();
        Api a4 = f4.get();
        int success = (a3.status() == 200 ? 1 : 0) + (a4.status() == 200 ? 1 : 0);
        assertEquals(1, success, "应恰有一个订单派单成功：" + a3.raw() + " / " + a4.raw());
        Api loser = a3.status() == 200 ? a4 : a3;
        assertEquals(409, loser.status());
        assertTrue(List.of(60002, 60003).contains(loser.code()), loser.raw());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM delivery_task WHERE order_id IN (3,4)"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM orders WHERE id IN (3,4) AND status='ASSIGNED'"));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM orders WHERE id IN (3,4) AND status='READY'"));
        assertEquals("LOADING", dbString("SELECT status FROM drone WHERE id=1"));
        long winnerTask = dbLong("SELECT id FROM delivery_task WHERE order_id IN (3,4)");
        long winnerOrder = dbLong("SELECT order_id FROM delivery_task WHERE id=?", winnerTask);
        assertEquals(winnerTask, dbLong("SELECT current_task_id FROM drone WHERE id=1"));
        assertEquals(winnerOrder == 3 ? 650 : 830, dbLong("SELECT current_load_grams FROM drone WHERE id=1"));
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", winnerTask));
        // 失败订单保持 READY、无任务、未被占用
        long loserOrder = winnerOrder == 3 ? 4 : 3;
        assertEquals("READY", dbString("SELECT status FROM orders WHERE id=?", loserOrder));
        assertEquals(0, dbLong("SELECT COUNT(*) FROM delivery_task WHERE order_id=?", loserOrder));
        // 锁最终释放
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:lock:dispatch:order:3")));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey("winggo:lock:dispatch:order:4")));
    }

    private double dbNumber(String sql, Object... args) {
        Number n = jdbc.queryForObject(sql, Number.class, args);
        return n == null ? 0 : n.doubleValue();
    }

    /**
     * MySQL TINYINT(1) 经 queryForMap 会映射为 Boolean（0/1），统一转成 int 便于断言。
     *
     * @param value 列值
     * @return int 值
     */
    private int intOf(Object value) {
        if (value instanceof Boolean b) {
            return b ? 1 : 0;
        }
        return ((Number) value).intValue();
    }

    private List<String> texts(JsonNode array) {
        List<String> list = new ArrayList<>();
        for (JsonNode n : array) {
            list.add(n.asText());
        }
        return list;
    }
}
