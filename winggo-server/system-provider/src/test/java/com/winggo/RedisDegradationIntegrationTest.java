package com.winggo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.fasterxml.jackson.databind.JsonNode;
import com.winggo.support.BaseApiTest;

/**
 * Redis 不可用时的真实降级验证：独立 Spring 上下文把 Redis 指向未监听端口 6399，
 * 健康检查仍 200/UP，缓存读写/派单锁/状态推进/下单全部降级为数据库路径且功能正常。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.data.redis.port=6399",
        "spring.data.redis.timeout=300ms",
        "spring.data.redis.connect-timeout=200ms"
})
@ActiveProfiles("test")
class RedisDegradationIntegrationTest extends BaseApiTest {

    @Test
    @DisplayName("Redis 宕机时健康检查：HTTP 200、status=UP、database=UP、redis=DOWN")
    void healthStillUpWhenRedisDown() {
        Api api = request("GET", "/health", null, null);
        assertEquals(200, api.status());
        assertEquals(0, api.code());
        JsonNode h = api.data();
        assertEquals("UP", h.get("status").asText());
        assertEquals("UP", h.get("database").asText());
        assertEquals("DOWN", h.get("redis").asText());
    }

    @Test
    @DisplayName("Redis 宕机时核心链路仍可用：登录、看板、订单详情/追踪、派单（无锁降级）、推进、下单、商家接单")
    void coreFlowsWorkWithoutRedis() {
        long start = System.currentTimeMillis();
        String admin = login("admin");
        String c1 = login("customer1");
        String c2 = login("customer2");
        String m1 = login("merchant1");

        // 看板：缓存读/写失败均忽略，直接查库
        JsonNode dash = get("/admin/dashboard/overview", admin);
        assertEquals(17, dash.get("overview").get("totalOrders").asInt());
        assertNumber(dash.get("overview").get("todaySimulatedTurnover"), 437.0);
        assertNumber(dash.get("fleetSummary").get("averageBattery"), 65.3);
        // 再次读取（仍会尝试缓存）也不报错
        assertEquals(17, get("/admin/dashboard/overview", admin).get("overview").get("totalOrders").asInt());

        // 订单详情 + 追踪（详情缓存读写失败回退查库；追踪始终读库）
        JsonNode order1 = get("/orders/1", c1);
        assertEquals("WAIT_ACCEPT", order1.get("status").asText());
        JsonNode tracking7 = get("/orders/7/tracking", c2);
        assertEquals("DELIVERING", tracking7.get("orderStatus").asText());
        assertEquals(9, tracking7.get("traveled").size());
        assertEquals(16, tracking7.get("route").size());

        // 无人机详情（drone:realtime 缓存失败回退查库）
        JsonNode drone6 = get("/admin/drones/6", admin);
        assertEquals("DELIVERING", drone6.get("status").asText());
        assertEquals(1, drone6.get("currentTaskId").asInt());

        // 派单：Redis 锁失败 → 降级为纯数据库条件更新，仍成功
        JsonNode dispatch = post("/admin/dispatch/orders/4/auto", admin, map());
        assertTrue(dispatch.get("success").asBoolean());
        assertFalse(dispatch.get("idempotent").asBoolean());
        assertEquals("DRN-001", dispatch.get("droneCode").asText());
        long taskId = dispatch.get("taskId").asLong();
        assertEquals("ASSIGNED", dbString("SELECT status FROM orders WHERE id=4"));
        assertEquals("LOADING", dbString("SELECT status FROM drone WHERE id=1"));
        assertEquals(taskId, dbLong("SELECT current_task_id FROM drone WHERE id=1"));
        assertEquals(5, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));

        // 重复派单仍幂等；推进仍正常（缓存失效失败不影响事务）
        JsonNode again = post("/admin/dispatch/orders/4/auto", admin, map());
        assertTrue(again.get("idempotent").asBoolean());
        assertEquals(taskId, again.get("taskId").asLong());
        JsonNode started = post("/admin/orders/4/delivery/advance", admin, map("event", "START_DELIVERY"));
        assertEquals("DELIVERING", started.get("status").asText());
        assertEquals(77.9, jdbc.queryForObject("SELECT battery_percent FROM drone WHERE id=1", Double.class), 0.001);
        assertEquals(9, dbLong("SELECT COUNT(*) FROM trace_point WHERE task_id=?", taskId));
        JsonNode t = get("/orders/4/tracking", c2);
        assertEquals("DELIVERING", t.get("orderStatus").asText());
        assertEquals(9, t.get("traveled").size());

        // 下单仍可用（缓存失效失败不影响提交）
        JsonNode created = post("/orders", c1, map("items", List.of(map("dishId", 3, "quantity", 1)),
                "addressId", 1, "requestId", "redis-down-order-001"));
        long newOrderId = created.get("id").asLong();
        assertEquals(18, newOrderId);
        assertEquals("WAIT_ACCEPT", created.get("status").asText());
        assertNumber(created.get("totalAmount"), 22.5);
        JsonNode accepted = post("/merchant/orders/" + newOrderId + "/accept", m1, null);
        assertEquals("ACCEPTED", accepted.get("status").asText());
        JsonNode ready = post("/merchant/orders/" + newOrderId + "/ready", m1, null);
        assertEquals("READY", ready.get("status").asText());

        // 数据库是唯一事实源：新订单可在看板看到
        JsonNode dash2 = get("/admin/dashboard/overview", admin);
        assertEquals(18, dash2.get("overview").get("totalOrders").asInt());
        // WAIT_ACCEPT=1（种子）；READY = 种子 4 - 订单4 + 新单 = 4；
        // 订单4 已 START_DELIVERY → DELIVERING（种子订单7 + 订单4 = 2），ASSIGNED=0
        assertEquals(1, dash2.get("statusDistribution").get(0).get("count").asInt());
        assertEquals(4, dash2.get("statusDistribution").get(2).get("count").asInt());
        assertEquals(0, dash2.get("statusDistribution").get(3).get("count").asInt());
        assertEquals(2, dash2.get("statusDistribution").get(4).get("count").asInt());
        assertEquals(15, dash2.get("topMerchants").get(0).get("orderCount").asInt());

        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed < 45000, "Redis 降级路径耗时过长：" + elapsed + "ms");
        assertNotNull(admin);
    }

    @Test
    @DisplayName("Redis 不可用时的快速降级：一次失败后熔断窗口内跳过 Redis，8 次订单详情不再逐次等待超时")
    void degradedReadsFailFastAfterFailure() {
        String admin = login("admin");
        // 真实探测一次 Redis（不可达端口 6399）→ health 返回 redis=DOWN，并在 3s 退避窗口内标记降级
        Api h = request("GET", "/health", null, null);
        assertEquals(200, h.status());
        assertEquals("UP", h.data().get("status").asText());
        assertEquals("DOWN", h.data().get("redis").asText());

        long start = System.currentTimeMillis();
        for (int i = 0; i < 8; i++) {
            JsonNode o = get("/orders/8", admin);
            assertEquals("DELIVERED", o.get("status").asText());
            assertEquals(2, o.get("items").size());
            assertTrue(o.get("reviewed").isBoolean());
        }
        long elapsed = System.currentTimeMillis() - start;
        // 修复前：每次详情 = 读缓存等 500ms + 写缓存等 500ms（旧配置各 1.2s）→ 8 次必然 > 8s；
        // 修复后：1 次 health 探测失败后 3s 窗口内直接查库，8 次应远小于 2.5s。
        assertTrue(elapsed < 2500, "8 次降级订单详情总耗时 " + elapsed + "ms（应已跳过 Redis 快速查库）");
    }
}
