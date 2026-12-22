package com.winggo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.fasterxml.jackson.databind.JsonNode;
import com.winggo.support.BaseApiTest;
import com.winggo.support.DatabaseFixture;

/**
 * 机巢/无人机 CRUD 与运行态保护、看板空/正常数据聚合、缓存命中与失效、实时投影缓存。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class FleetDashboardIntegrationTest extends BaseApiTest {

    @Test
    @DisplayName("看板 seed 精确值：17/9/6/2/1、35.3%、437.00、13.9 分、机队 7/5/65.3/1、9 项状态、7 日趋势、Top 仅有效订单")
    void dashboardSeedMatchesContract() {
        String admin = login("admin");
        JsonNode d = get("/admin/dashboard/overview", admin);
        JsonNode ov = d.get("overview");
        assertEquals(17, ov.get("totalOrders").asInt());
        assertEquals(9, ov.get("todayOrders").asInt());
        assertEquals(6, ov.get("completedOrders").asInt());
        assertEquals(2, ov.get("cancelledOrders").asInt());
        assertEquals(1, ov.get("exceptionOrders").asInt());
        assertNumber(ov.get("completionRate"), 35.3);
        assertNumber(ov.get("todaySimulatedTurnover"), 437.00);
        assertNumber(ov.get("averageDeliveryMinutes"), 13.9);

        JsonNode fleet = d.get("fleetSummary");
        assertEquals(7, fleet.get("totalDrones").asInt());
        assertEquals(5, fleet.get("standbyCount").asInt());
        assertNumber(fleet.get("averageBattery"), 65.3);
        assertEquals(1, fleet.get("lowBatteryCount").asInt());

        // 状态分布固定 9 项，顺序与契约一致，和 = 17
        JsonNode dist = d.get("statusDistribution");
        assertEquals(9, dist.size());
        String[] expected = {"WAIT_ACCEPT", "ACCEPTED", "READY", "ASSIGNED", "DELIVERING",
                "DELIVERED", "COMPLETED", "CANCELLED", "EXCEPTION"};
        int[] counts = {1, 1, 4, 0, 1, 1, 6, 2, 1};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], dist.get(i).get("status").asText());
            assertEquals(counts[i], dist.get(i).get("count").asInt(), expected[i]);
            assertFalse(dist.get(i).get("label").asText().isBlank());
        }
        assertEquals("待接单", dist.get(0).get("label").asText());
        assertEquals("已出餐/待派单", dist.get(2).get("label").asText());
        assertEquals(17, sumCounts(dist));

        // 机队状态分布固定 6 项，和 = 7
        JsonNode fdist = d.get("fleetStatusDistribution");
        assertEquals(6, fdist.size());
        String[] fExpected = {"STANDBY", "LOADING", "DELIVERING", "LANDING", "RETURNING", "CHARGING"};
        int[] fCounts = {5, 0, 1, 0, 0, 1};
        for (int i = 0; i < fExpected.length; i++) {
            assertEquals(fExpected[i], fdist.get(i).get("status").asText());
            assertEquals(fCounts[i], fdist.get(i).get("count").asInt(), fExpected[i]);
            assertFalse(fdist.get(i).get("label").asText().isBlank());
        }
        assertEquals(7, sumCounts(fdist));

        // 近 7 日趋势：升序、末项今日、缺失补 0；全部 seed 订单都落在近 7 日
        String today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();
        JsonNode trend = d.get("orderTrend");
        assertEquals(7, trend.size());
        assertEquals(LocalDate.now(ZoneId.of("Asia/Shanghai")).minusDays(6).toString(), trend.get(0).get("date").asText());
        assertEquals(today, trend.get(6).get("date").asText());
        long trendOrders = 0;
        long trendCompleted = 0;
        for (JsonNode item : trend) {
            assertTrue(item.get("completedCount").asLong() <= item.get("orderCount").asLong());
            trendOrders += item.get("orderCount").asLong();
            trendCompleted += item.get("completedCount").asLong();
        }
        assertEquals(17, trendOrders);
        assertEquals(6, trendCompleted);
        assertEquals(9, trend.get(6).get("orderCount").asLong());
        assertEquals(1, trend.get(6).get("completedCount").asLong());
        assertEquals(2, trend.get(5).get("orderCount").asLong());
        assertEquals(1, trend.get(5).get("completedCount").asLong());
        assertEquals(2, trend.get(3).get("orderCount").asLong());
        assertEquals(1, trend.get(3).get("completedCount").asLong());
        assertEquals(0, trend.get(2).get("completedCount").asLong() - 1);

        // Top 商家：仅有效订单（排除 2 CANCELLED + 1 EXCEPTION）→ 14 单
        JsonNode topMerchants = d.get("topMerchants");
        assertEquals(1, topMerchants.size());
        assertEquals(1, topMerchants.get(0).get("merchantId").asInt());
        assertEquals("云栈轻食·东区店", topMerchants.get(0).get("shopName").asText());
        assertEquals(14, topMerchants.get(0).get("orderCount").asLong());
        double validAmount = dbNumber("SELECT COALESCE(SUM(total_amount),0) FROM orders WHERE status NOT IN ('CANCELLED','EXCEPTION')");
        assertNumber(topMerchants.get(0).get("amount"), validAmount);

        // Top 菜品（有效订单明细）：dish3 6 份、dish7 4 份（208 元）、dish1 4 份（107.2 元）、dish5 3 份、dish2 2 份
        JsonNode topDishes = d.get("topDishes");
        assertEquals(5, topDishes.size());
        assertEquals(3, topDishes.get(0).get("dishId").asInt());
        assertEquals(6, topDishes.get(0).get("quantity").asLong());
        assertNumber(topDishes.get(0).get("amount"), 135.0);
        assertEquals(7, topDishes.get(1).get("dishId").asInt());
        assertEquals(4, topDishes.get(1).get("quantity").asLong());
        assertNumber(topDishes.get(1).get("amount"), 208.0);
        assertEquals(1, topDishes.get(2).get("dishId").asInt());
        assertEquals(4, topDishes.get(2).get("quantity").asLong());
        assertNumber(topDishes.get(2).get("amount"), 107.2);
        // dish5 亦为 4 份（订单 1/4/8/12），金额 48.0；同为 4 份时按金额降序：dish7(208) > dish1(107.2) > dish5(48)
        assertEquals(5, topDishes.get(3).get("dishId").asInt());
        assertEquals(4, topDishes.get(3).get("quantity").asLong());
        assertNumber(topDishes.get(3).get("amount"), 48.0);
        assertEquals(2, topDishes.get(4).get("dishId").asInt());
        assertEquals("黑椒牛肉卷饼", topDishes.get(0).get("dishName").asText());
        assertTrue(d.get("generatedAt").asText().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"));

        // 403：非管理员
        assertEquals(30002, fail("GET", "/admin/dashboard/overview", 403, login("customer1"), null).code());
        assertEquals(30002, fail("GET", "/admin/dashboard/overview", 403, login("merchant1"), null).code());
    }

    @Test
    @DisplayName("看板空库：所有标量为 0、状态/机队分布全 0、趋势 7 项全 0、Top 为空数组、不报错")
    void dashboardEmptyDatabase() {
        String admin = login("admin");
        // 清空全部业务表；仅把管理员账号放回以保持 Token 鉴权可用（看板业务数据仍为空）
        String phone = dbString("SELECT phone FROM sys_user WHERE id=1");
        String hash = dbString("SELECT password_hash FROM sys_user WHERE id=1");
        String nickname = dbString("SELECT nickname FROM sys_user WHERE id=1");
        DatabaseFixture.truncateAll(jdbc, stringRedisTemplate);
        jdbc.update("INSERT INTO sys_user (id, username, phone, password_hash, nickname, role, status) "
                + "VALUES (1, 'admin', ?, ?, ?, 'ADMIN', 'ACTIVE')", phone, hash, nickname);
        JsonNode d = get("/admin/dashboard/overview", admin);
        JsonNode ov = d.get("overview");
        for (String key : List.of("totalOrders", "todayOrders", "completedOrders", "cancelledOrders", "exceptionOrders")) {
            assertEquals(0, ov.get(key).asInt(), key);
        }
        assertNumber(ov.get("completionRate"), 0.0);
        assertNumber(ov.get("todaySimulatedTurnover"), 0.0);
        assertNumber(ov.get("averageDeliveryMinutes"), 0.0);
        JsonNode fleet = d.get("fleetSummary");
        assertEquals(0, fleet.get("totalDrones").asInt());
        assertEquals(0, fleet.get("standbyCount").asInt());
        assertNumber(fleet.get("averageBattery"), 0.0);
        assertEquals(0, fleet.get("lowBatteryCount").asInt());
        assertEquals(9, d.get("statusDistribution").size());
        assertEquals(0, sumCounts(d.get("statusDistribution")));
        assertEquals(6, d.get("fleetStatusDistribution").size());
        assertEquals(0, sumCounts(d.get("fleetStatusDistribution")));
        assertEquals(7, d.get("orderTrend").size());
        for (JsonNode t : d.get("orderTrend")) {
            assertEquals(0, t.get("orderCount").asInt());
            assertEquals(0, t.get("completedCount").asInt());
        }
        assertTrue(d.get("topMerchants").isArray());
        assertEquals(0, d.get("topMerchants").size());
        assertEquals(0, d.get("topDishes").size());
        assertNotNull(d.get("generatedAt").asText());
        // 空队列
        assertEquals(0, get("/admin/dispatch/pending", admin).size());
        assertEquals(0, get("/admin/dispatch/active", admin).size());
    }

    @Test
    @DisplayName("看板缓存：命中缓存返回快照、TTL≤30s；下单/取消/审核/机队变更后失效并按真实数据重算（Top 仅有效订单）")
    void dashboardCacheAndInvalidation() {
        String admin = login("admin");
        String c1 = login("customer1");
        get("/admin/dashboard/overview", admin);
        String key = "winggo:dashboard:overview";
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        Long ttl = stringRedisTemplate.getExpire(key);
        assertNotNull(ttl);
        assertTrue(ttl > 0 && ttl <= 30, "TTL=" + ttl);

        // 绕过应用直接改库：仍命中缓存（证明读的是缓存）→ 删除缓存后读库得到新值
        jdbc.update("UPDATE orders SET status='CANCELLED' WHERE id=1");
        JsonNode cached = get("/admin/dashboard/overview", admin);
        assertEquals(2, cached.get("overview").get("cancelledOrders").asInt());
        stringRedisTemplate.delete(key);
        JsonNode fresh = get("/admin/dashboard/overview", admin);
        assertEquals(3, fresh.get("overview").get("cancelledOrders").asInt());
        assertEquals(0, fresh.get("statusDistribution").get(0).get("count").asInt());
        assertEquals(3, fresh.get("statusDistribution").get(7).get("count").asInt());

        // 重置到干净种子
        DatabaseFixture.reset(dataSource, stringRedisTemplate);
        // 下单 → 缓存失效；有效订单使商家有效订单数 +1，总额增加
        JsonNode order = post("/orders", c1, map("items", List.of(map("dishId", 3, "quantity", 1)),
                "addressId", 1, "requestId", "dash-cache-001"));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        JsonNode d1 = get("/admin/dashboard/overview", admin);
        assertEquals(18, d1.get("overview").get("totalOrders").asInt());
        assertEquals(10, d1.get("overview").get("todayOrders").asInt());
        assertEquals(2, d1.get("statusDistribution").get(0).get("count").asInt());
        assertEquals(15, d1.get("topMerchants").get(0).get("orderCount").asInt());
        assertNumber(d1.get("overview").get("todaySimulatedTurnover"), 437.0 + 22.5);
        assertNumber(d1.get("topMerchants").get(0).get("amount"), 647.4 + 22.5);

        // 取消该订单（WAIT_ACCEPT → CANCELLED）→ 失效；有效订单回到 14，总额恢复；总单数仍 18
        post("/orders/" + order.get("id").asLong() + "/cancel", c1, map("reason", "缓存失效验证"));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        JsonNode d2 = get("/admin/dashboard/overview", admin);
        assertEquals(18, d2.get("overview").get("totalOrders").asInt());
        assertEquals(3, d2.get("overview").get("cancelledOrders").asInt());
        assertEquals(14, d2.get("topMerchants").get(0).get("orderCount").asInt());
        assertNumber(d2.get("topMerchants").get(0).get("amount"), validAmountDb());
        // 被取消订单的商品不计入 topDishes
        for (JsonNode td : d2.get("topDishes")) {
            assertTrue(td.get("dishId").asInt() != 3 || td.get("quantity").asLong() == 6, "取消订单不应增加销量");
        }

        // 入驻审核 → 缓存失效
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        post("/admin/merchants/2/audit", admin, map("approved", true, "remark", "看板缓存审核失效"));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        get("/admin/dashboard/overview", admin);

        // 机队新增 → 缓存失效，totalDrones 8 / status 分布 STANDBY +1
        JsonNode drone = post("/admin/drones", admin, map("code", "DRN-DASH-01", "model", "看板测试机",
                "nestId", 1, "maxPayloadGrams", 1000, "initialBatteryPercent", 50));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        JsonNode d3 = get("/admin/dashboard/overview", admin);
        assertEquals(8, d3.get("fleetSummary").get("totalDrones").asInt());
        assertEquals(6, d3.get("fleetSummary").get("standbyCount").asInt());
        assertEquals(6, d3.get("fleetStatusDistribution").get(0).get("count").asInt());
        // 删除无人机 → 失效回到 7
        delete("/admin/drones/" + drone.get("id").asLong(), admin);
        JsonNode d4 = get("/admin/dashboard/overview", admin);
        assertEquals(7, d4.get("fleetSummary").get("totalDrones").asInt());
        assertEquals(5, d4.get("fleetSummary").get("standbyCount").asInt());
        assertEquals(18, d4.get("overview").get("totalOrders").asInt());
    }

    @Test
    @DisplayName("机巢 CRUD、编号/名称唯一 70001/70002、删除保护 70003、容量校验与统计")
    void nestCrudUniquenessAndDeleteGuards() {
        String admin = login("admin");
        JsonNode list = get("/admin/nests", admin);
        assertEquals(3, list.get("total").asInt());
        JsonNode n1 = list.get("items").get(0);
        assertEquals("NEST-EAST-01", n1.get("code").asText());
        assertEquals(3, n1.get("droneCount").asInt());
        assertEquals(2, n1.get("availableDroneCount").asInt());
        assertEquals("ENABLED", n1.get("status").asText());
        assertEquals("启用", n1.get("statusLabel").asText());
        // 停用机巢 3 只有 DRN-007 一架；停用后可用数按 0 计
        assertEquals(1, list.get("items").get(2).get("droneCount").asInt());
        assertEquals(0, list.get("items").get(2).get("availableDroneCount").asInt());
        assertEquals("停用", list.get("items").get(2).get("statusLabel").asText());
        assertEquals(70000, fail("GET", "/admin/nests/99999", 404, admin, null).code());
        assertEquals(30002, fail("GET", "/admin/nests", 403, login("merchant1"), null).code());

        JsonNode created = post("/admin/nests", admin, map("code", "NEST-T-01", "name", "测试机巢",
                "locationName", "测试楼顶", "x", 500, "y", 500, "capacity", 2, "remark", "临时"));
        long id = created.get("id").asLong();
        assertEquals("ENABLED", created.get("status").asText());
        assertEquals(0, created.get("droneCount").asInt());
        assertEquals(0, created.get("availableDroneCount").asInt());
        assertNumber(created.get("x"), 500.0);

        assertEquals(70001, fail("POST", "/admin/nests", 409, admin, map("code", "NEST-T-01", "name", "另一个",
                "locationName", "x", "x", 1, "y", 1, "capacity", 1)).code());
        assertEquals(70002, fail("POST", "/admin/nests", 409, admin, map("code", "NEST-T-02", "name", "测试机巢",
                "locationName", "x", "x", 1, "y", 1, "capacity", 1)).code());
        assertEquals(10001, fail("POST", "/admin/nests", 400, admin, map("code", "NEST-T-03", "name", "x",
                "locationName", "x", "x", 1, "y", 1, "capacity", 0)).code());
        assertEquals(10001, fail("POST", "/admin/nests", 400, admin, map("code", "NEST-T-03", "name", "x",
                "locationName", "x", "x", 1001, "y", 1, "capacity", 1)).code());
        assertEquals(10001, fail("POST", "/admin/nests", 400, admin, map("name", "x",
                "locationName", "x", "x", 1, "y", 1, "capacity", 1)).code());

        JsonNode updated = put("/admin/nests/" + id, admin, map("name", "测试机巢改", "capacity", 3, "x", 520));
        assertEquals("测试机巢改", updated.get("name").asText());
        assertEquals(3, updated.get("capacity").asInt());
        assertNumber(updated.get("x"), 520.0);
        assertEquals("NEST-T-01", updated.get("code").asText());
        assertEquals(70002, fail("PUT", "/admin/nests/" + id, 409, admin, map("name", "东区起飞点")).code());
        assertEquals(70001, fail("PUT", "/admin/nests/" + id, 409, admin, map("code", "NEST-EAST-01")).code());
        assertEquals(1, get("/admin/nests?keyword=测试", admin).get("total").asInt());
        assertEquals(1, get("/admin/nests?status=DISABLED", admin).get("total").asInt());
        // 种子 2 个启用机巢 + 本用例新建的 NEST-T-01（默认 ENABLED）= 3
        assertEquals(3, get("/admin/nests?status=ENABLED", admin).get("total").asInt());

        JsonNode disabled = patch("/admin/nests/" + id + "/status", admin, map("status", "DISABLED"));
        assertEquals("DISABLED", disabled.get("status").asText());
        assertEquals("停用", disabled.get("statusLabel").asText());
        assertEquals(10001, fail("PATCH", "/admin/nests/" + id + "/status", 400, admin, map("status", "BAD")).code());
        assertEquals(70000, fail("PATCH", "/admin/nests/99999/status", 404, admin, map("status", "ENABLED")).code());

        // 删除保护：机巢 3 有无人机 DRN-007；机巢 1 有无人机与任务
        assertEquals(70003, fail("DELETE", "/admin/nests/3", 409, admin, null).code());
        assertEquals(70003, fail("DELETE", "/admin/nests/1", 409, admin, null).code());
        assertEquals(70000, fail("DELETE", "/admin/nests/99999", 404, admin, null).code());
        delete("/admin/nests/" + id, admin);
        assertEquals(70000, fail("GET", "/admin/nests/" + id, 404, admin, null).code());
    }

    @Test
    @DisplayName("无人机 CRUD：编号唯一 70011、机巢容量 70005、初始态、运行态字段不可经档案接口修改、运行中改巢 70015、删除保护 70012")
    void droneCrudRuntimeProtection() {
        String admin = login("admin");
        JsonNode nest = post("/admin/nests", admin, map("code", "NEST-D-01", "name", "无人机测试巢",
                "locationName", "测试位置", "x", 400, "y", 400, "capacity", 1));
        long nestId = nest.get("id").asLong();

        JsonNode created = post("/admin/drones", admin, map("code", "DRN-T-01", "model", "测试机 T1",
                "nestId", nestId, "maxPayloadGrams", 1200, "ratedEnduranceMinutes", 25,
                "initialBatteryPercent", 88, "remark", "新增测试"));
        long droneId = created.get("id").asLong();
        assertEquals("STANDBY", created.get("status").asText());
        assertEquals("待命", created.get("statusLabel").asText());
        assertNumber(created.get("batteryPercent"), 88.0);
        assertEquals(0, created.get("currentLoadGrams").asInt());
        assertTrue(created.get("currentTaskId").isNull());
        assertTrue(created.get("currentOrderId").isNull());
        assertEquals(1200, created.get("remainingPayloadGrams").asInt());
        assertEquals(25, created.get("ratedEnduranceMinutes").asInt());
        assertNumber(created.get("energyPer100Units"), 2.50);
        assertEquals("无人机测试巢", created.get("nestName").asText());

        // 唯一性、容量满、机巢不存在、参数校验
        assertEquals(70011, fail("POST", "/admin/drones", 409, admin, map("code", "DRN-T-01", "model", "重复",
                "nestId", 1, "maxPayloadGrams", 1000, "initialBatteryPercent", 80)).code());
        assertEquals(70005, fail("POST", "/admin/drones", 409, admin, map("code", "DRN-T-02", "model", "容量满",
                "nestId", nestId, "maxPayloadGrams", 1000, "initialBatteryPercent", 80)).code());
        assertEquals(70000, fail("POST", "/admin/drones", 404, admin, map("code", "DRN-T-03", "model", "无巢",
                "nestId", 99999, "maxPayloadGrams", 1000, "initialBatteryPercent", 80)).code());
        assertEquals(10001, fail("POST", "/admin/drones", 400, admin, map("code", "DRN-T-04", "model", "电量",
                "nestId", 1, "maxPayloadGrams", 1000, "initialBatteryPercent", 101)).code());
        assertEquals(10001, fail("POST", "/admin/drones", 400, admin, map("code", "DRN-T-05", "model", "载重",
                "nestId", 1, "maxPayloadGrams", 0, "initialBatteryPercent", 80)).code());
        assertEquals(10001, fail("POST", "/admin/drones", 400, admin, map("model", "缺编号",
                "nestId", 1, "maxPayloadGrams", 1000, "initialBatteryPercent", 80)).code());

        // 有无人机时巢不可删
        assertEquals(70003, fail("DELETE", "/admin/nests/" + nestId, 409, admin, null).code());
        // 巢容量不能降到现有无人机数以下；容量 0 属于参数校验失败
        assertEquals(70006, fail("PUT", "/admin/nests/1", 409, admin, map("capacity", 2)).code());
        assertEquals(400, fail("PUT", "/admin/nests/" + nestId, 400, admin, map("capacity", 0)).status());

        // 档案编辑夹带运行态字段 → 绝不生效
        JsonNode edited = put("/admin/drones/" + droneId, admin, map("model", "测试机 T1-改", "nestId", nestId,
                "maxPayloadGrams", 1300, "ratedEnduranceMinutes", 30, "remark", "只改档案",
                "status", "DELIVERING", "batteryPercent", 1, "currentTaskId", 1, "currentLoadGrams", 999));
        assertEquals("测试机 T1-改", edited.get("model").asText());
        assertEquals(1300, edited.get("maxPayloadGrams").asInt());
        assertEquals(30, edited.get("ratedEnduranceMinutes").asInt());
        assertEquals("STANDBY", edited.get("status").asText());
        assertNumber(edited.get("batteryPercent"), 88.0);
        assertEquals(0, edited.get("currentLoadGrams").asInt());
        assertTrue(edited.get("currentTaskId").isNull());
        assertEquals("STANDBY", dbString("SELECT status FROM drone WHERE id=?", droneId));
        assertEquals(88.0, dbNumber("SELECT battery_percent FROM drone WHERE id=?", droneId), 0.001);
        assertEquals(0, dbLong("SELECT current_load_grams FROM drone WHERE id=?", droneId));
        assertTrue(jdbc.queryForObject("SELECT current_task_id FROM drone WHERE id=?", Long.class, droneId) == null);

        // 待命无人机可换巢（新巢容量 3）；换入已满机巢 70005
        JsonNode moved = put("/admin/drones/" + droneId, admin, map("nestId", 1));
        assertEquals(1, moved.get("nestId").asInt());
        assertEquals("东区起飞点", moved.get("nestName").asText());
        // 用新巢的最后一格再放一架 → 已有满巢时换入返回 70005
        post("/admin/drones", admin, map("code", "DRN-T-02", "model", "只占位", "nestId", nestId,
                "maxPayloadGrams", 800, "initialBatteryPercent", 60));
        assertEquals(70005, fail("PUT", "/admin/drones/" + droneId, 409, admin, map("nestId", nestId)).code());

        // 运行中无人机：档案可改，但改 nestId → 70015，且不产生部分更新
        JsonNode runningEdited = put("/admin/drones/6", admin, map("model", "运行中改型号", "remark", "运行中可改档案"));
        assertEquals("运行中改型号", runningEdited.get("model").asText());
        assertEquals("DELIVERING", runningEdited.get("status").asText());
        assertEquals(64.0, runningEdited.get("batteryPercent").asDouble(), 0.01);
        assertEquals(1, runningEdited.get("currentTaskId").asInt());
        assertEquals(1140, runningEdited.get("currentLoadGrams").asInt());
        assertEquals(70015, fail("PUT", "/admin/drones/6", 409, admin, map("nestId", 1, "model", "不应生效")).code());
        assertEquals(2, dbLong("SELECT nest_id FROM drone WHERE id=6"));
        assertEquals("运行中改型号", dbString("SELECT model FROM drone WHERE id=6"));
        assertEquals(70010, fail("PUT", "/admin/drones/99999", 404, admin, map("model", "x")).code());
        assertEquals(70010, fail("DELETE", "/admin/drones/99999", 404, admin, null).code());

        // 删除保护：有任务历史 70012；无历史新机可物理删除
        assertEquals(70012, fail("DELETE", "/admin/drones/1", 409, admin, null).code());
        assertEquals(70012, fail("DELETE", "/admin/drones/6", 409, admin, null).code());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM drone WHERE id=1"));
        delete("/admin/drones/" + droneId, admin);
        assertEquals(0, dbLong("SELECT COUNT(*) FROM drone WHERE id=?", droneId));
        // 占位机删除后新巢为空可删
        long holderId = dbLong("SELECT id FROM drone WHERE code='DRN-T-02'");
        delete("/admin/drones/" + holderId, admin);
        delete("/admin/nests/" + nestId, admin);
        assertEquals(0, dbLong("SELECT COUNT(*) FROM drone_nest WHERE id=?", nestId));
    }

    @Test
    @DisplayName("无人机列表/详情/实时投影缓存：筛选、当前订单信息、TTL≤120s、档案更新后缓存失效")
    void droneListDetailAndRealtimeCache() {
        String admin = login("admin");
        JsonNode list = get("/admin/drones?page=1&size=100", admin);
        assertEquals(7, list.get("total").asInt());
        assertEquals(7, list.get("items").size());
        for (int i = 0; i < 7; i++) {
            assertEquals(i + 1, list.get("items").get(i).get("id").asInt());
        }
        assertEquals(5, get("/admin/drones?status=STANDBY", admin).get("total").asInt());
        assertEquals(1, get("/admin/drones?status=CHARGING", admin).get("total").asInt());
        assertEquals(3, get("/admin/drones?nestId=1", admin).get("total").asInt());
        assertEquals(1, get("/admin/drones?keyword=DRN-006", admin).get("total").asInt());
        assertEquals(4, get("/admin/drones?keyword=翼航", admin).get("total").asInt());
        assertEquals(10001, fail("GET", "/admin/drones?status=BAD", 400, admin, null).code());

        JsonNode d6 = get("/admin/drones/6", admin);
        assertEquals("DRN-006", d6.get("code").asText());
        assertEquals("DELIVERING", d6.get("status").asText());
        assertEquals("配送中", d6.get("statusLabel").asText());
        assertEquals(1, d6.get("currentTaskId").asInt());
        assertEquals(7, d6.get("currentOrderId").asInt());
        assertEquals(dbString("SELECT order_no FROM orders WHERE id=7"), d6.get("currentOrderNo").asText());
        assertEquals("DELIVERING", d6.get("currentTaskStatus").asText());
        assertEquals("西区起飞点", d6.get("nestName").asText());
        assertEquals(860, d6.get("remainingPayloadGrams").asInt());
        assertNumber(d6.get("batteryPercent"), 64.0);

        JsonNode d5 = get("/admin/drones/5", admin);
        assertEquals(2, d5.get("currentTaskId").asInt());
        assertEquals(8, d5.get("currentOrderId").asInt());
        assertEquals("CHARGING", d5.get("currentTaskStatus").asText());
        assertNumber(d5.get("batteryPercent"), 48.0);
        JsonNode d1 = get("/admin/drones/1", admin);
        assertTrue(d1.get("currentTaskId").isNull());
        assertTrue(d1.get("currentOrderId").isNull());
        assertTrue(d1.get("currentOrderNo").isNull());
        assertTrue(d1.get("currentTaskStatus").isNull());
        assertEquals("东区起飞点", d1.get("nestName").asText());

        // 实时投影缓存：GET 详情后写入，TTL ≤ 120s；档案更新后失效
        String key = "winggo:drone:realtime:1";
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        Long ttl = stringRedisTemplate.getExpire(key);
        assertNotNull(ttl);
        assertTrue(ttl > 0 && ttl <= 120, "TTL=" + ttl);
        JsonNode cached = get("/admin/drones/1", admin);
        assertEquals("STANDBY", cached.get("status").asText());
        put("/admin/drones/1", admin, map("remark", "缓存失效验证"));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        JsonNode after = get("/admin/drones/1", admin);
        assertEquals("缓存失效验证", after.get("remark").asText());
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey(key)));
        assertEquals(70010, fail("GET", "/admin/drones/99999", 404, admin, null).code());
    }

    private int sumCounts(JsonNode dist) {
        int sum = 0;
        for (JsonNode n : dist) {
            sum += n.get("count").asInt();
        }
        return sum;
    }

    private double dbNumber(String sql, Object... args) {
        Number n = jdbc.queryForObject(sql, Number.class, args);
        return n == null ? 0 : n.doubleValue();
    }

    private double validAmountDb() {
        BigDecimal v = jdbc.queryForObject(
                "SELECT COALESCE(SUM(total_amount),0) FROM orders WHERE status NOT IN ('CANCELLED','EXCEPTION')",
                BigDecimal.class);
        return v == null ? 0 : v.doubleValue();
    }
}
