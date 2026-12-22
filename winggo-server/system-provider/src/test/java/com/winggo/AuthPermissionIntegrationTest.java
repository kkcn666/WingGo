package com.winggo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.fasterxml.jackson.databind.JsonNode;
import com.winggo.support.BaseApiTest;

/**
 * 认证、角色权限、数据归属、地址 CRUD 与统一错误结构集成测试（真实 HTTP + winggo_test）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AuthPermissionIntegrationTest extends BaseApiTest {

    @Test
    @DisplayName("健康检查：MySQL UP、Redis 可选、HTTP 200 与统一 Result")
    void healthOk() {
        Api api = request("GET", "/health", null, null);
        assertEquals(200, api.status());
        assertEquals(0, api.code());
        assertEquals("success", api.body().get("message").asText());
        assertTrue(api.body().get("timestamp").asText().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"));
        JsonNode h = api.data();
        assertEquals("winggo-server", h.get("service").asText());
        assertEquals("UP", h.get("status").asText());
        assertEquals("UP", h.get("database").asText());
        assertTrue(List.of("UP", "DOWN", "DEGRADED").contains(h.get("redis").asText()));
        assertTrue(h.get("time").asText().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"));
    }

    @Test
    @DisplayName("演示账号登录、错误口令 20003、手机号登录与 /auth/me 脱敏/商家状态")
    void loginAndMe() {
        JsonNode admin = post("/auth/login", null, map("account", "admin", "password", "WingGo@2026"));
        assertTrue(admin.get("token").asText().length() > 30);
        assertEquals("Bearer", admin.get("tokenType").asText());
        assertTrue(admin.get("expiresInSeconds").asInt() > 0);
        assertEquals("ADMIN", admin.get("user").get("role").asText());
        assertEquals("平台管理员", admin.get("user").get("roleLabel").asText());
        assertFalse(admin.get("user").has("passwordHash"));
        assertFalse(admin.get("user").has("password_hash"));
        assertFalse(admin.toString().contains("passwordHash"));
        assertFalse(admin.toString().contains("$2a$"));

        Api bad = fail("POST", "/auth/login", 401, null, map("account", "admin", "password", "wrong-password"));
        assertEquals(20003, bad.code());
        Api unknown = fail("POST", "/auth/login", 401, null, map("account", "nobody", "password", "WingGo@2026"));
        assertEquals(20003, unknown.code());

        JsonNode phoneLogin = post("/auth/login", null, map("account", "13800000001", "password", "WingGo@2026"));
        JsonNode cu = phoneLogin.get("user");
        assertEquals("CUSTOMER", cu.get("role").asText());
        assertEquals("林小满", cu.get("nickname").asText());
        assertEquals("138****0001", cu.get("maskedPhone").asText());
        assertTrue(cu.get("merchantId").isNull());
        assertTrue(cu.get("merchantStatus").isNull());
        assertTrue(cu.get("merchantName").isNull());

        String customer1 = phoneLogin.get("token").asText();
        JsonNode me = get("/auth/me", customer1);
        assertEquals("138****0001", me.get("maskedPhone").asText());
        assertEquals("CUSTOMER", me.get("role").asText());

        String merchant1 = login("merchant1");
        JsonNode m1 = get("/auth/me", merchant1);
        assertEquals("MERCHANT", m1.get("role").asText());
        assertEquals(1, m1.get("merchantId").asInt());
        assertEquals("APPROVED", m1.get("merchantStatus").asText());
        assertEquals("云栈轻食·东区店", m1.get("merchantName").asText());
        assertEquals("139****0001", m1.get("maskedPhone").asText());

        JsonNode m2 = get("/auth/me", login("merchant2"));
        assertEquals(2, m2.get("merchantId").asInt());
        assertEquals("PENDING", m2.get("merchantStatus").asText());
    }

    @Test
    @DisplayName("注册校验、角色强制为 CUSTOMER、用户名/手机号唯一冲突")
    void registerValidationAndDuplicates() {
        fail("POST", "/auth/register", 400, null, map("username", "ab", "phone", "13812345678", "password", "GoodPass123"));
        fail("POST", "/auth/register", 400, null, map("username", "bad-name", "phone", "13812345678", "password", "GoodPass123"));
        fail("POST", "/auth/register", 400, null, map("username", "valid_name", "phone", "12345", "password", "GoodPass123"));
        fail("POST", "/auth/register", 400, null, map("username", "valid_name", "phone", "13812345678", "password", "abcdefgh"));
        fail("POST", "/auth/register", 400, null, map("username", "valid_name", "phone", "13812345678", "password", "12345678"));
        fail("POST", "/auth/register", 400, null, map("username", "valid_name", "phone", "13812345678", "password", "short1"));

        Map<String, Object> body = map("username", "fresh_user", "phone", "13812345678",
                "password", "GoodPass123", "nickname", "新用户", "role", "ADMIN");
        JsonNode auth = post("/auth/register", null, body);
        assertEquals("CUSTOMER", auth.get("user").get("role").asText());
        assertEquals("fresh_user", auth.get("user").get("username").asText());
        assertEquals("138****5678", auth.get("user").get("maskedPhone").asText());
        assertNotNull(auth.get("token").asText());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM sys_user WHERE username='fresh_user' AND role='CUSTOMER'"));

        Api dupName = fail("POST", "/auth/register", 409, null,
                map("username", "fresh_user", "phone", "13812345679", "password", "GoodPass123"));
        assertEquals(20005, dupName.code());
        Api dupPhone = fail("POST", "/auth/register", 409, null,
                map("username", "fresh_user2", "phone", "13812345678", "password", "GoodPass123"));
        assertEquals(20006, dupPhone.code());

        String token = login("fresh_user", "GoodPass123");
        JsonNode me = get("/auth/me", token);
        assertTrue(me.get("merchantId").isNull());
        assertEquals("新用户", me.get("nickname").asText());
        // 密码只存 BCrypt 哈希
        String hash = dbString("SELECT password_hash FROM sys_user WHERE username='fresh_user'");
        assertTrue(hash.startsWith("$2"));
        assertFalse(hash.contains("GoodPass123"));
    }

    @Test
    @DisplayName("修改密码：旧密码校验、新密码规则、旧口令失效")
    void changePassword() {
        registerAndLogin("pwd_user", "13811112222");
        String token = login("pwd_user", "Test@12345");
        Api wrongOld = fail("PUT", "/auth/password", 400, token,
                map("oldPassword", "WrongOld123", "newPassword", "NewPass456"));
        assertEquals(20007, wrongOld.code());
        fail("PUT", "/auth/password", 400, token, map("oldPassword", "Test@12345", "newPassword", "weak"));
        JsonNode data = put("/auth/password", token, map("oldPassword", "Test@12345", "newPassword", "NewPass456"));
        assertTrue(data.isNull());
        fail("POST", "/auth/login", 401, null, map("account", "pwd_user", "password", "Test@12345"));
        String newToken = login("pwd_user", "NewPass456");
        assertEquals("pwd_user", get("/auth/me", newToken).get("username").asText());
        // 退出登录：无状态，仅返回成功
        assertTrue(post("/auth/logout", newToken, null).isNull());
    }

    @Test
    @DisplayName("401/403：未登录、无效 Token、角色不允许、方法与路径错误、非法 JSON 均返回统一结构")
    void unauthorizedAndRoleForbidden() {
        assertEquals(20000, fail("GET", "/admin/orders", 401, null, null).code());
        assertEquals(20001, fail("GET", "/admin/orders", 401, "not.a.jwt", null).code());
        assertEquals(20001, fail("GET", "/auth/me", 401, "", null).code());

        String customer1 = login("customer1");
        String merchant1 = login("merchant1");
        String admin = login("admin");

        assertEquals(30002, fail("GET", "/admin/orders", 403, customer1, null).code());
        assertEquals(30002, fail("POST", "/admin/dispatch/orders/3/auto", 403, customer1, map()).code());
        assertEquals(30002, fail("GET", "/admin/dashboard/overview", 403, customer1, null).code());
        assertEquals(30002, fail("GET", "/admin/orders", 403, merchant1, null).code());
        assertEquals(30002, fail("GET", "/merchant/dishes", 403, admin, null).code());
        assertEquals(30002, fail("GET", "/merchant/orders", 403, admin, null).code());
        assertEquals(30002, fail("GET", "/merchant/profile", 403, customer1, null).code());
        assertEquals(30002, fail("GET", "/orders", 403, admin, null).code());
        assertEquals(30002, fail("POST", "/orders", 403, merchant1, map()).code());
        assertEquals(30002, fail("POST", "/orders/1/confirm", 403, admin, null).code());

        // 公开接口无需 Token
        assertEquals(1, get("/public/merchants", null).size());

        // 统一 404 / 405 / 400 结构
        Api notFound = fail("GET", "/does-not-exist", 404, admin, null);
        assertEquals(10002, notFound.code());
        Api methodNotAllowed = fail("DELETE", "/auth/login", 405, null, null);
        assertEquals(10005, methodNotAllowed.code());
        // 类型不匹配的 JSON → 10006
        Api badJson = fail("POST", "/auth/login", 400, null, map("account", List.of("a"), "password", "x"));
        assertEquals(10006, badJson.code());
        // 分页/枚举校验 → 10001
        assertEquals(10001, fail("GET", "/admin/orders?page=0", 400, admin, null).code());
        assertEquals(10001, fail("GET", "/admin/orders?size=101", 400, admin, null).code());
        assertEquals(10001, fail("GET", "/admin/orders?page=abc", 400, admin, null).code());
        assertEquals(10001, fail("GET", "/admin/orders?status=NOT_A_STATUS", 400, admin, null).code());
        assertEquals(10001, fail("GET", "/admin/orders?statusGroup=NOT_A_GROUP", 400, admin, null).code());
        assertEquals(400, fail("GET", "/admin/orders?size=0", 400, admin, null).status());
        // 不存在的路径参数资源
        assertEquals(50000, fail("GET", "/orders/99999", 404, admin, null).code());
    }

    @Test
    @DisplayName("待审核商家仅可看 profile 与入驻状态；经营接口 40001；PUT profile 40001")
    void pendingMerchantRestrictions() {
        String merchant2 = login("merchant2");
        JsonNode profile = get("/merchant/profile", merchant2);
        assertEquals(2, profile.get("id").asInt());
        assertEquals("PENDING", profile.get("status").asText());
        assertEquals("待审核", profile.get("statusLabel").asText());
        JsonNode mine = get("/merchant-applications/mine", merchant2);
        assertEquals(2, mine.get("id").asInt());

        for (String path : List.of("/merchant/dishes", "/merchant/categories", "/merchant/orders", "/merchant/reviews")) {
            Api api = fail("GET", path, 403, merchant2, null);
            assertEquals(40001, api.code(), path + " 应返回 40001");
        }
        Api putProfile = fail("PUT", "/merchant/profile", 403, merchant2,
                map("contactName", "待审核不可改"));
        assertEquals(40001, putProfile.code());
        Api reapply = fail("POST", "/merchant-applications", 409, merchant2,
                map("shopName", "重复提交", "contactName", "周叔", "contactPhone", "13900000002",
                        "addressDetail", "x", "pickupX", 1, "pickupY", 1, "businessHours", "10:00-20:00"));
        assertEquals(40002, reapply.code());

        // 管理员通过后，同一旧 Token 即可进入经营接口（角色/状态以数据库为准）
        post("/admin/merchants/2/audit", login("admin"), map("approved", true, "remark", "资料齐全"));
        JsonNode dishes = get("/merchant/dishes?page=1&size=20", merchant2);
        assertEquals(5, dishes.get("total").asInt());
        assertEquals("APPROVED", get("/auth/me", merchant2).get("merchantStatus").asText());
        JsonNode updated = put("/merchant/profile", merchant2, map("contactName", "周叔（改）"));
        assertEquals("周叔（改）", updated.get("contactName").asText());
        assertEquals("APPROVED", updated.get("status").asText());
        assertEquals("巷口热卤·西区店", updated.get("shopName").asText());

        // 消费者没有商家档案
        assertTrue(get("/merchant-applications/mine", login("customer2")).isNull());
    }

    @Test
    @DisplayName("订单与地址数据归属：跨用户 403/30001；本人/本店/ADMIN 可读")
    void orderAndAddressOwnership() {
        String c1 = login("customer1");
        String c2 = login("customer2");
        String m1 = login("merchant1");
        String admin = login("admin");

        assertEquals(30001, fail("GET", "/orders/1", 403, c2, null).code());
        assertEquals(30001, fail("GET", "/orders/1/tracking", 403, c2, null).code());
        assertEquals(30001, fail("POST", "/orders/1/confirm", 403, c2, null).code());
        assertEquals(30001, fail("POST", "/orders/1/review", 403, c2, map("rating", 5)).code());
        assertEquals(30001, fail("PUT", "/addresses/1", 403, c2,
                map("receiverName", "越权", "phone", "13800000002", "addressDetail", "x", "x", 1, "y", 1)).code());
        assertEquals(30001, fail("DELETE", "/addresses/1", 403, c2, null).code());
        assertEquals(30001, fail("PUT", "/addresses/1/default", 403, c2, null).code());
        assertEquals(30001, fail("GET", "/orders/7/tracking", 403, c1, null).code());

        // 本人 / 本店 / ADMIN 可读
        assertEquals(1, get("/orders/1", c1).get("id").asInt());
        assertEquals(1, get("/orders/1", admin).get("id").asInt());
        assertEquals(1, get("/orders/1", m1).get("id").asInt());
        assertEquals(7, get("/orders/7/tracking", m1).get("orderId").asInt());
        assertEquals(7, get("/orders/7/tracking", admin).get("orderId").asInt());
        assertEquals(7, get("/orders/7/tracking", c2).get("orderId").asInt());
        // 他人地址不被修改
        assertEquals(41000, fail("PUT", "/addresses/99999", 404, c1,
                map("receiverName", "x", "phone", "13800000001", "addressDetail", "x", "x", 1, "y", 1)).code());
        assertEquals("林小满", get("/addresses", c1).get(0).get("receiverName").asText());
    }

    @Test
    @DisplayName("地址 CRUD、默认地址规则、部分更新与删除默认回填")
    void addressCrudAndDefaultRules() {
        String c1 = login("customer1");
        JsonNode list = get("/addresses", c1);
        assertEquals(3, list.size());
        assertEquals(1, list.get(0).get("id").asInt());
        assertEquals(1, list.get(0).get("isDefault").asInt());
        assertEquals(5, list.get(1).get("id").asInt());

        // 新增非默认
        JsonNode created = post("/addresses", c1, map("receiverName", "新收货人", "phone", "13800000001",
                "addressDetail", "东区 9 号楼 101", "x", 123.456, "y", 456.78, "isDefault", false));
        long newId = created.get("id").asLong();
        assertEquals(0, created.get("isDefault").asInt());
        assertEquals(123.46, created.get("x").asDouble(), 0.0001);
        assertEquals(4, get("/addresses", c1).size());
        assertTrue(created.get("createdAt").asText().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"));

        // 新增默认 → 取消其余默认
        JsonNode createdDefault = post("/addresses", c1, map("receiverName", "默认人", "phone", "13800000001",
                "addressDetail", "默认地址", "x", 10, "y", 20, "isDefault", true));
        long defaultId = createdDefault.get("id").asLong();
        assertEquals(1, createdDefault.get("isDefault").asInt());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM consumer_address WHERE user_id=4 AND is_default=1"));
        assertEquals(defaultId, get("/addresses", c1).get(0).get("id").asLong());

        // 部分更新：只改地址描述
        JsonNode updated = put("/addresses/" + newId, c1, map("addressDetail", "仅改描述"));
        assertEquals("仅改描述", updated.get("addressDetail").asText());
        assertEquals("新收货人", updated.get("receiverName").asText());

        // 设默认
        JsonNode setDefault = put("/addresses/" + newId + "/default", c1, null);
        assertEquals(1, setDefault.get("isDefault").asInt());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM consumer_address WHERE user_id=4 AND is_default=1"));
        assertEquals(newId, get("/addresses", c1).get(0).get("id").asLong());

        // 删除默认地址 → 剩余第一条（id 升序）成为默认
        delete("/addresses/" + newId, c1);
        assertEquals(1, dbLong("SELECT COUNT(*) FROM consumer_address WHERE user_id=4 AND is_default=1"));
        long newDefaultId = dbLong("SELECT id FROM consumer_address WHERE user_id=4 AND is_default=1");
        assertEquals(dbLong("SELECT MIN(id) FROM consumer_address WHERE user_id=4"), newDefaultId);
        assertEquals(4, get("/addresses", c1).size());

        // 校验
        fail("POST", "/addresses", 400, c1, map("receiverName", "x", "phone", "13800000001",
                "addressDetail", "x", "x", -1, "y", 10));
        fail("POST", "/addresses", 400, c1, map("receiverName", "x", "phone", "123",
                "addressDetail", "x", "x", 1, "y", 10));
        fail("POST", "/addresses", 400, c1, map("phone", "13800000001", "addressDetail", "x", "x", 1, "y", 10));
    }

    @Test
    @DisplayName("地址上限 20 条：第 21 条 409/41001；首个地址自动默认")
    void addressLimitAndFirstDefault() {
        String token = registerAndLogin("addr_max", "13822223333");
        JsonNode first = post("/addresses", token, map("receiverName", "甲", "phone", "13822223333",
                "addressDetail", "地址 1", "x", 100, "y", 100));
        assertEquals(1, first.get("isDefault").asInt());
        for (int i = 2; i <= 20; i++) {
            JsonNode a = post("/addresses", token, map("receiverName", "甲", "phone", "13822223333",
                    "addressDetail", "地址 " + i, "x", 100 + i, "y", 100 + i, "isDefault", false));
            assertEquals(0, a.get("isDefault").asInt());
        }
        assertEquals(20, get("/addresses", token).size());
        Api api = fail("POST", "/addresses", 409, token, map("receiverName", "甲", "phone", "13822223333",
                "addressDetail", "地址 21", "x", 1, "y", 1));
        assertEquals(41001, api.code());
        assertEquals(20, dbLong("SELECT COUNT(*) FROM consumer_address WHERE user_id=(SELECT id FROM sys_user WHERE username='addr_max')"));
    }

    @Test
    @DisplayName("停用账号：登录 403/20004，旧 Token 访问 403/20004")
    void disabledAccountCannotLogin() {
        String token = login("customer2");
        jdbc.update("UPDATE sys_user SET status='DISABLED' WHERE id=5");
        Api login = fail("POST", "/auth/login", 403, null, map("account", "customer2", "password", "WingGo@2026"));
        assertEquals(20004, login.code());
        Api me = fail("GET", "/auth/me", 403, token, null);
        assertEquals(20004, me.code());
        // 恢复后旧 Token 重新可用（无状态 JWT，每次从库读取状态）
        jdbc.update("UPDATE sys_user SET status='ACTIVE' WHERE id=5");
        assertEquals("customer2", get("/auth/me", token).get("username").asText());
    }
}
