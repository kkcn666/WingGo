package com.winggo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.fasterxml.jackson.databind.JsonNode;
import com.winggo.support.BaseApiTest;

/**
 * 公开菜单、商家入驻审核、分类/菜品管理、下单重算与幂等、商家履约、确认收货与评价、列表筛选。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class MerchantDishOrderIntegrationTest extends BaseApiTest {

    @Test
    @DisplayName("公开菜单只返回 APPROVED 商家与 APPROVED+ON_SALE 未删除菜品；不可售统一 40008")
    void publicMenuFilters() {
        JsonNode merchants = get("/public/merchants", null);
        assertEquals(1, merchants.size());
        JsonNode m1 = merchants.get(0);
        assertEquals(1, m1.get("id").asInt());
        assertEquals("云栈轻食·东区店", m1.get("shopName").asText());
        assertEquals("APPROVED", m1.get("status").asText());
        assertNumber(m1.get("rating"), 4.33);
        assertEquals(3, m1.get("reviewCount").asInt());
        assertEquals(7, m1.get("dishCount").asInt());

        JsonNode menu = get("/public/merchants/1/menu", null);
        assertEquals(1, menu.get("merchant").get("id").asInt());
        assertEquals(3, menu.get("categories").size());
        assertEquals(7, menu.get("dishes").size());
        for (JsonNode d : menu.get("dishes")) {
            assertEquals("APPROVED", d.get("auditStatus").asText());
            assertEquals("ON_SALE", d.get("status").asText());
            assertEquals("云栈轻食·东区店", d.get("merchantName").asText());
            assertFalse(d.get("id").asInt() == 8 || d.get("id").asInt() == 9);
        }
        // 分类按 sortOrder 升序：能量轻食碗(3 可售)、手作卷饼(2)、鲜榨饮品(2)
        assertEquals("能量轻食碗", menu.get("categories").get(0).get("name").asText());
        assertEquals(3, menu.get("categories").get(0).get("dishCount").asInt());

        assertEquals(40000, fail("GET", "/public/merchants/2", 404, null, null).code());
        assertEquals(40000, fail("GET", "/public/merchants/2/menu", 404, null, null).code());
        assertEquals(40000, fail("GET", "/public/merchants/999", 404, null, null).code());
        assertEquals(40008, fail("GET", "/public/dishes/8", 404, null, null).code());
        assertEquals(40008, fail("GET", "/public/dishes/9", 404, null, null).code());
        assertEquals(40008, fail("GET", "/public/dishes/999", 404, null, null).code());
        JsonNode dish1 = get("/public/dishes/1", null);
        assertEquals("香煎鸡胸能量碗", dish1.get("name").asText());
        assertEquals("能量轻食碗", dish1.get("categoryName").asText());
        assertNumber(dish1.get("price"), 26.80);
        assertEquals("APPROVED", dish1.get("auditStatus").asText());
        assertEquals("已通过", dish1.get("auditLabel").asText());
        assertEquals("已上架", dish1.get("statusLabel").asText());
    }

    @Test
    @DisplayName("入驻申请：PENDING 再提交 40002、驳回必填原因 40004、重提更新原记录、通过升级角色、店名冲突 40016")
    void merchantAuditAndReapply() {
        String admin = login("admin");
        String token = registerAndLogin("apply_owner", "13833334444");
        long userId = dbLong("SELECT id FROM sys_user WHERE username='apply_owner'");

        Map<String, Object> application = map("shopName", "申请测试店", "contactName", "申请人",
                "contactPhone", "13833334444", "addressDetail", "北区 1 号档口",
                "pickupX", 300, "pickupY", 310.5, "businessHours", "09:00-21:00",
                "description", "测试简介", "logoUrl", "/images/merchant-01.svg");
        JsonNode created = post("/merchant-applications", token, application);
        long merchantId = created.get("id").asLong();
        assertEquals("PENDING", created.get("status").asText());
        assertEquals("待审核", created.get("statusLabel").asText());
        assertEquals(userId, created.get("ownerUserId").asLong());
        assertTrue(created.get("auditRemark").isNull());
        assertEquals(0, created.get("reviewCount").asInt());
        assertEquals(0, created.get("dishCount").asInt());

        JsonNode me = get("/auth/me", token);
        assertEquals("CUSTOMER", me.get("role").asText());
        assertEquals(merchantId, me.get("merchantId").asLong());
        assertEquals("PENDING", me.get("merchantStatus").asText());
        assertEquals(merchantId, get("/merchant-applications/mine", token).get("id").asLong());

        // 已有 PENDING 申请 → 40002
        assertEquals(40002, fail("POST", "/merchant-applications", 409, token, application).code());
        // 管理端筛选
        JsonNode filtered = get("/admin/merchants?status=PENDING&keyword=申请测试", admin);
        assertEquals(1, filtered.get("total").asInt());
        assertEquals(merchantId, filtered.get("items").get(0).get("id").asLong());

        // 驳回必须填原因
        assertEquals(40004, fail("POST", "/admin/merchants/" + merchantId + "/audit", 400, admin,
                map("approved", false)).code());
        assertEquals(40004, fail("POST", "/admin/merchants/" + merchantId + "/audit", 400, admin,
                map("approved", false, "remark", "   ")).code());
        JsonNode rejected = post("/admin/merchants/" + merchantId + "/audit", admin,
                map("approved", false, "remark", "资料不清晰"));
        assertEquals("REJECTED", rejected.get("status").asText());
        assertEquals("资料不清晰", rejected.get("auditRemark").asText());
        assertNotNull(rejected.get("auditedAt").asText());
        // 非 PENDING 不可再审
        assertEquals(40003, fail("POST", "/admin/merchants/" + merchantId + "/audit", 409, admin,
                map("approved", true)).code());
        assertEquals("CUSTOMER", get("/auth/me", token).get("role").asText());

        // 被驳回后可重提：同一记录重置 PENDING 并清空旧审核信息
        Map<String, Object> reapply = map("shopName", "申请测试店（重提）", "contactName", "申请人",
                "contactPhone", "13833334444", "addressDetail", "北区 1 号档口",
                "pickupX", 300, "pickupY", 310.5, "businessHours", "09:00-21:00");
        JsonNode resubmitted = post("/merchant-applications", token, reapply);
        assertEquals(merchantId, resubmitted.get("id").asLong());
        assertEquals("PENDING", resubmitted.get("status").asText());
        assertTrue(resubmitted.get("auditRemark").isNull());
        assertTrue(resubmitted.get("auditedAt").isNull());
        assertEquals("申请测试店（重提）", resubmitted.get("shopName").asText());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM merchant WHERE owner_user_id=?", userId));

        // 店名与他人冲突 → 40016
        String token2 = registerAndLogin("apply_owner2", "13833335555");
        Map<String, Object> dupName = map("shopName", "申请测试店（重提）", "contactName", "申请人2",
                "contactPhone", "13833335555", "addressDetail", "北区 2 号档口",
                "pickupX", 300, "pickupY", 310, "businessHours", "09:00-21:00");
        assertEquals(40016, fail("POST", "/merchant-applications", 409, token2, dupName).code());

        // 通过：owner 角色升级为 MERCHANT，旧 Token 立即生效
        JsonNode approved = post("/admin/merchants/" + merchantId + "/audit", admin,
                map("approved", true, "remark", "资料齐全，通过"));
        assertEquals("APPROVED", approved.get("status").asText());
        assertEquals("资料齐全，通过", approved.get("auditRemark").asText());
        JsonNode meAfter = get("/auth/me", token);
        assertEquals("MERCHANT", meAfter.get("role").asText());
        assertEquals("APPROVED", meAfter.get("merchantStatus").asText());
        assertEquals("申请测试店（重提）", meAfter.get("merchantName").asText());
        assertEquals(0, get("/merchant/dishes", token).get("total").asInt());
        // 已通过后不可再提交
        assertEquals(40002, fail("POST", "/merchant-applications", 409, token, reapply).code());
        // 种子中已通过的 merchant1 也不可再审
        assertEquals(40003, fail("POST", "/admin/merchants/1/audit", 409, admin,
                map("approved", true)).code());
    }

    @Test
    @DisplayName("分类 CRUD：重名 40006、跨店 40014、有菜不可删 40007、空分类可删")
    void categoryCrudAndOwnership() {
        String admin = login("admin");
        String m1 = login("merchant1");
        String m2 = login("merchant2");

        JsonNode categories = get("/merchant/categories", m1);
        assertEquals(3, categories.size());
        assertEquals("能量轻食碗", categories.get(0).get("name").asText());
        assertEquals(4, categories.get(0).get("dishCount").asInt());
        assertEquals(3, categories.get(1).get("dishCount").asInt());
        assertEquals(2, categories.get(2).get("dishCount").asInt());

        JsonNode created = post("/merchant/categories", m1, map("name", "新品分类", "sortOrder", 5));
        long catId = created.get("id").asLong();
        assertEquals("新品分类", created.get("name").asText());
        assertEquals(0, created.get("dishCount").asInt());
        assertEquals(40006, fail("POST", "/merchant/categories", 409, m1, map("name", "新品分类")).code());
        assertEquals(40006, fail("POST", "/merchant/categories", 409, m1, map("name", "能量轻食碗")).code());
        fail("POST", "/merchant/categories", 400, m1, map("name", ""));

        JsonNode updated = put("/merchant/categories/" + catId, m1, map("name", "新品分类2", "sortOrder", 9));
        assertEquals("新品分类2", updated.get("name").asText());
        assertEquals(9, updated.get("sortOrder").asInt());
        assertEquals(40006, fail("PUT", "/merchant/categories/" + catId, 409, m1, map("name", "手作卷饼")).code());

        // 跨店分类：40014
        post("/admin/merchants/2/audit", admin, map("approved", true));
        assertEquals(40014, fail("PUT", "/merchant/categories/4", 403, m1, map("name", "抢分类")).code());
        assertEquals(40014, fail("DELETE", "/merchant/categories/4", 403, m1, null).code());
        assertEquals(40014, fail("PUT", "/merchant/categories/" + catId, 403, m2, map("name", "抢分类2")).code());
        assertEquals(40005, fail("PUT", "/merchant/categories/99999", 404, m1, map("name", "x")).code());

        // 有未删除菜品不可删
        assertEquals(40007, fail("DELETE", "/merchant/categories/1", 409, m1, null).code());
        assertEquals(200, request("DELETE", "/merchant/categories/" + catId, m1, null).status());
        assertEquals(40005, fail("DELETE", "/merchant/categories/" + catId, 404, m1, null).code());

        // 软删除菜品仍被外键引用：创建分类 → 菜品 → 软删除 → 分类可删（历史菜品迁移到同店其他分类）
        JsonNode tempCat = post("/merchant/categories", m1, map("name", "临时分类"));
        long tempCatId = tempCat.get("id").asLong();
        JsonNode tempDish = post("/merchant/dishes", m1, map("name", "临时菜", "categoryId", tempCatId,
                "price", 5.5, "weightGrams", 100));
        long tempDishId = tempDish.get("id").asLong();
        delete("/merchant/dishes/" + tempDishId, m1);
        assertEquals(200, request("DELETE", "/merchant/categories/" + tempCatId, m1, null).status());
        assertEquals(0, dbLong("SELECT COUNT(*) FROM dish_category WHERE id=?", tempCatId));
        assertEquals(1, dbLong("SELECT deleted FROM dish WHERE id=?", tempDishId));
        assertTrue(dbLong("SELECT category_id FROM dish WHERE id=?", tempDishId) != tempCatId);
    }

    @Test
    @DisplayName("菜品新增/审核/上架/编辑重置/驳回/软删除与跨店越权（30001/40014）")
    void dishLifecycleAuditAndOwnership() {
        String admin = login("admin");
        String m1 = login("merchant1");
        String m2 = login("merchant2");
        post("/admin/merchants/2/audit", admin, map("approved", true));

        // 新建 → PENDING + OFF_SALE；显式 status 字段可保留但公开仍受 APPROVED 限制
        JsonNode created = post("/merchant/dishes", m1, map("name", "E2E 新菜", "categoryId", 1,
                "description", "测试菜品", "price", 12.34, "weightGrams", 500,
                "imageUrl", "/images/dish-01.svg"));
        long dishId = created.get("id").asLong();
        assertEquals("PENDING", created.get("auditStatus").asText());
        assertEquals("OFF_SALE", created.get("status").asText());
        assertEquals("云栈轻食·东区店", created.get("merchantName").asText());
        assertEquals("能量轻食碗", created.get("categoryName").asText());
        assertEquals(0, created.get("salesCount").asInt());
        assertTrue(created.get("auditRemark").isNull());
        assertNumber(created.get("price"), 12.34);

        JsonNode explicitOnSale = post("/merchant/dishes", m1, map("name", "显式上架新菜", "categoryId", 1,
                "price", 8, "weightGrams", 300, "status", "ON_SALE"));
        assertEquals("PENDING", explicitOnSale.get("auditStatus").asText());
        assertEquals("ON_SALE", explicitOnSale.get("status").asText());
        assertEquals(40008, fail("GET", "/public/dishes/" + explicitOnSale.get("id").asLong(), 404, null, null).code());

        // 未通过审核不可上架
        assertEquals(40013, fail("PATCH", "/merchant/dishes/" + dishId + "/status", 409, m1,
                map("status", "ON_SALE")).code());
        assertEquals(40013, fail("PATCH", "/merchant/dishes/" + explicitOnSale.get("id").asLong() + "/status", 409, m1,
                map("status", "ON_SALE")).code());

        // 管理员通过（不改 status）
        JsonNode approved = post("/admin/dishes/" + dishId + "/audit", admin, map("approved", true));
        assertEquals("APPROVED", approved.get("auditStatus").asText());
        assertEquals("OFF_SALE", approved.get("status").asText());
        assertTrue(approved.get("auditRemark").isNull());
        assertEquals(40010, fail("POST", "/admin/dishes/" + dishId + "/audit", 409, admin,
                map("approved", true)).code());

        // 上架后公开可见
        JsonNode onSale = patch("/merchant/dishes/" + dishId + "/status", m1, map("status", "ON_SALE"));
        assertEquals("ON_SALE", onSale.get("status").asText());
        assertEquals("已上架", onSale.get("statusLabel").asText());
        JsonNode menu = get("/public/merchants/1/menu", null);
        assertTrue(ids(menu.get("dishes")).contains((int) dishId));
        assertEquals(dishId, get("/public/dishes/" + dishId, null).get("id").asLong());

        // 编辑内容 → 强制 PENDING + OFF_SALE 并清空审核意见
        JsonNode edited = put("/merchant/dishes/" + dishId, m1, map("name", "E2E 新菜（升级）",
                "categoryId", 2, "description", "升级描述", "price", 19.9, "weightGrams", 620,
                "imageUrl", "/images/dish-02.svg", "status", "ON_SALE"));
        assertEquals("PENDING", edited.get("auditStatus").asText());
        assertEquals("OFF_SALE", edited.get("status").asText());
        assertTrue(edited.get("auditRemark").isNull());
        assertNumber(edited.get("price"), 19.9);
        assertEquals("手作卷饼", edited.get("categoryName").asText());
        assertFalse(ids(get("/public/merchants/1/menu", null).get("dishes")).contains((int) dishId));
        assertEquals(40008, fail("GET", "/public/dishes/" + dishId, 404, null, null).code());

        // 驳回：必填原因，置 REJECTED + OFF_SALE
        assertEquals(40011, fail("POST", "/admin/dishes/" + dishId + "/audit", 400, admin,
                map("approved", false)).code());
        JsonNode rejected = post("/admin/dishes/" + dishId + "/audit", admin,
                map("approved", false, "remark", "图片不清晰"));
        assertEquals("REJECTED", rejected.get("auditStatus").asText());
        assertEquals("OFF_SALE", rejected.get("status").asText());
        assertEquals("图片不清晰", rejected.get("auditRemark").asText());
        assertEquals(40010, fail("POST", "/admin/dishes/" + dishId + "/audit", 409, admin,
                map("approved", true)).code());
        assertEquals(40013, fail("PATCH", "/merchant/dishes/" + dishId + "/status", 409, m1,
                map("status", "ON_SALE")).code());

        // 跨店越权：30001；跨店分类 40014；不存在分类 40005
        assertEquals(30001, fail("GET", "/merchant/dishes/1", 403, m2, null).code());
        assertEquals(30001, fail("PATCH", "/merchant/dishes/1/status", 403, m2, map("status", "OFF_SALE")).code());
        assertEquals(30001, fail("PUT", "/merchant/dishes/1", 403, m2, map("name", "抢菜")).code());
        assertEquals(30001, fail("DELETE", "/merchant/dishes/1", 403, m2, null).code());
        assertEquals(40014, fail("POST", "/merchant/dishes", 403, m1, map("name", "越权分类菜",
                "categoryId", 4, "price", 9.9, "weightGrams", 300)).code());
        assertEquals(40005, fail("POST", "/merchant/dishes", 404, m1, map("name", "无分类菜",
                "categoryId", 99999, "price", 9.9, "weightGrams", 300)).code());
        // 校验
        assertEquals(10001, fail("POST", "/merchant/dishes", 400, m1, map("name", "价格非法",
                "categoryId", 1, "price", 0, "weightGrams", 300)).code());
        assertEquals(10001, fail("POST", "/merchant/dishes", 400, m1, map("name", "价格三位小数",
                "categoryId", 1, "price", 1.234, "weightGrams", 300)).code());
        assertEquals(10001, fail("POST", "/merchant/dishes", 400, m1, map("name", "重量非法",
                "categoryId", 1, "price", 9.9, "weightGrams", 10001)).code());
        assertEquals(10001, fail("POST", "/merchant/dishes", 400, m1, map("name", " ",
                "categoryId", 1, "price", 9.9, "weightGrams", 300)).code());
        assertEquals(10001, fail("PATCH", "/merchant/dishes/" + dishId + "/status", 400, m1,
                map("status", "UNKNOWN")).code());

        // 删除（软删除）→ 公开/商家/管理端均不可见；历史订单快照另行验证
        delete("/merchant/dishes/" + dishId, m1);
        assertEquals(40008, fail("GET", "/public/dishes/" + dishId, 404, null, null).code());
        assertEquals(40008, fail("GET", "/merchant/dishes/" + dishId, 404, m1, null).code());
        assertEquals(40008, fail("GET", "/admin/dishes/" + dishId, 404, admin, null).code());
        assertEquals(1, dbLong("SELECT deleted FROM dish WHERE id=?", dishId));
        assertFalse(ids(get("/admin/dishes?keyword=E2E 新菜", admin).get("items")).contains((int) dishId));

        // 管理端列表筛选
        assertEquals(5, get("/admin/dishes?merchantId=2&page=1&size=20", admin).get("total").asInt());
        // seed PENDING 6 条 + 本用例新建且未审的“显式上架新菜” 1 条 = 7
        assertEquals(7, get("/admin/dishes?auditStatus=PENDING&page=1&size=20", admin).get("total").asInt());
        assertEquals(1, get("/merchant/dishes?keyword=黑椒牛肉卷饼", m1).get("total").asInt());
        // 用别家分类筛选属于越权分类 → 403/40014
        assertEquals(40014, fail("GET", "/merchant/dishes?categoryId=4", 403, m1, null).code());
    }

    @Test
    @DisplayName("下单：服务端重算金额/重量、保存快照、忽略前端金额/状态字段、requestId 幂等、当日单号序列")
    void orderCreateRecomputeSnapshotAndIdempotency() {
        String c1 = login("customer1");
        Map<String, Object> body = map("items", List.of(
                        map("dishId", 3, "quantity", 2, "unitPrice", 0.01),
                        map("dishId", 5, "quantity", 1)),
                "addressId", 1, "remark", "测试下单备注", "requestId", "test-idem-001",
                "totalAmount", 0.01, "productAmount", 0.01, "deliveryFee", 99, "status", "COMPLETED",
                "payStatus", "UNPAID", "customerId", 5, "merchantId", 2);
        JsonNode order = post("/orders", c1, body);
        long orderId = order.get("id").asLong();
        // 22.50*2 + 12.00 = 57.00；520*2 + 350 = 1390g
        assertNumber(order.get("productAmount"), 57.00);
        assertNumber(order.get("totalAmount"), 57.00);
        assertNumber(order.get("deliveryFee"), 0.00);
        assertEquals(1390, order.get("totalWeightGrams").asInt());
        assertEquals("WAIT_ACCEPT", order.get("status").asText());
        assertEquals("待接单", order.get("statusLabel").asText());
        assertEquals("SIMULATED_PAID", order.get("payStatus").asText());
        assertTrue(order.get("paymentNo").asText().startsWith("PAY-"));
        assertFalse(order.get("paidAt").isNull());
        assertEquals("林小满", order.get("customerNickname").asText());
        assertEquals("云栈轻食·东区店", order.get("merchantName").asText());
        assertEquals("东区 3 号学生公寓 412 室", order.get("receiverAddress").asText());
        assertEquals("林小满", order.get("receiverName").asText());
        assertEquals("13800000001", order.get("receiverPhone").asText());
        assertNumber(order.get("receiverX"), 700);
        assertNumber(order.get("receiverY"), 610);
        assertEquals("云栈轻食·东区店", order.get("pickupName").asText());
        assertEquals("东区食堂一层 A12 档口", order.get("pickupAddress").asText());
        assertNumber(order.get("pickupX"), 260);
        assertNumber(order.get("pickupY"), 430);
        assertEquals("测试下单备注", order.get("remark").asText());
        assertEquals(3, order.get("itemCount").asInt());
        assertEquals("黑椒牛肉卷饼 ×2 等 3 件", order.get("itemSummary").asText());
        assertEquals("/images/dish-03.svg", order.get("coverImage").asText());
        assertEquals(2, order.get("items").size());
        JsonNode item0 = order.get("items").get(0);
        assertEquals(3, item0.get("dishId").asInt());
        assertEquals("黑椒牛肉卷饼", item0.get("dishName").asText());
        assertNumber(item0.get("unitPrice"), 22.5);
        assertEquals(2, item0.get("quantity").asInt());
        assertEquals(520, item0.get("weightGrams").asInt());
        assertNumber(item0.get("subtotal"), 45.0);
        assertNumber(order.get("items").get(1).get("subtotal"), 12.0);
        assertTrue(order.get("review").isNull());
        assertTrue(order.get("drone").isNull());
        assertTrue(order.get("task").isNull());
        assertTrue(order.get("taskId").isNull());
        assertFalse(order.get("reviewed").asBoolean());
        assertEquals(1, order.get("timeline").size());
        assertEquals("ORDER_CREATED", order.get("timeline").get(0).get("event").asText());
        assertEquals("WAIT_ACCEPT", order.get("timeline").get(0).get("status").asText());
        assertEquals("CUSTOMER", order.get("timeline").get(0).get("operatorRole").asText());
        assertTrue(order.get("availableActions").get("cancel").asBoolean());
        assertFalse(order.get("availableActions").get("accept").asBoolean());
        assertFalse(order.get("availableActions").get("confirmReceipt").asBoolean());
        assertFalse(order.get("availableActions").get("dispatch").asBoolean());
        assertEquals(0, order.get("availableActions").get("advanceEvents").size());

        // 单号格式：WG + 当日 yyyyMMdd + 4 位序列（seed 当日 0001..0009，新单从 0010 起）
        String today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString().replace("-", "");
        String orderNo = order.get("orderNo").asText();
        assertTrue(orderNo.matches("^WG\\d{12}$"), "订单号格式异常：" + orderNo);
        assertEquals("WG" + today + "0010", orderNo);
        // 数据库真实落库（含金额与快照；前端篡改字段被忽略）
        assertEquals(57.00, jdbc.queryForObject("SELECT total_amount FROM orders WHERE id=?", Double.class, orderId), 0.0001);
        assertEquals("WAIT_ACCEPT", dbString("SELECT status FROM orders WHERE id=?", orderId));
        assertEquals(1390, dbLong("SELECT total_weight_grams FROM orders WHERE id=?", orderId));
        assertEquals("SIMULATED_PAID", dbString("SELECT pay_status FROM orders WHERE id=?", orderId));
        assertEquals(2, dbLong("SELECT COUNT(*) FROM order_item WHERE order_id=?", orderId));
        assertEquals(1, dbLong("SELECT COUNT(*) FROM status_transition_log WHERE order_id=? AND resource_type='ORDER' AND event='ORDER_CREATED'", orderId));
        // 销量累计（seed：dish3=95，dish5=44）
        assertEquals(97, dbLong("SELECT sales_count FROM dish WHERE id=3"));
        assertEquals(45, dbLong("SELECT sales_count FROM dish WHERE id=5"));

        // 同一 requestId 重复提交：返回原订单，不重复建单；即使请求体不同
        JsonNode dup = post("/orders", c1, map("items", List.of(map("dishId", 1, "quantity", 1)),
                "addressId", 2, "remark", "重复点击", "requestId", "test-idem-001"));
        assertEquals(orderId, dup.get("id").asLong());
        assertEquals("黑椒牛肉卷饼 ×2 等 3 件", dup.get("itemSummary").asText());
        assertEquals(1, dbLong("SELECT COUNT(*) FROM orders WHERE customer_id=4 AND request_id='test-idem-001'"));
        assertEquals(18, dbLong("SELECT COUNT(*) FROM orders"));
        assertEquals(97, dbLong("SELECT sales_count FROM dish WHERE id=3"));

        // 新 requestId → 新订单，单号递增
        JsonNode second = post("/orders", c1, map("items", List.of(map("dishId", 1, "quantity", 1)),
                "addressId", 1, "requestId", "test-idem-002"));
        assertEquals(19, second.get("id").asLong());
        assertEquals("WG" + today + "0011", second.get("orderNo").asText());
        assertEquals("香煎鸡胸能量碗 ×1", second.get("itemSummary").asText());

        // 软删除菜品后：订单快照仍完整、公开不可见、不可再下单
        delete("/merchant/dishes/3", login("merchant1"));
        JsonNode snapshot = get("/orders/" + orderId, c1);
        assertEquals("黑椒牛肉卷饼", snapshot.get("items").get(0).get("dishName").asText());
        assertNumber(snapshot.get("items").get(0).get("unitPrice"), 22.5);
        assertEquals(40008, fail("GET", "/public/dishes/3", 404, null, null).code());
        assertEquals(50003, fail("POST", "/orders", 409, c1, map("items", List.of(map("dishId", 3, "quantity", 1)),
                "addressId", 1)).code());
    }

    @Test
    @DisplayName("下单校验：空明细 50002、数量 50011、不可售 50003、跨商家 50004、地址 50005、备注/批次号 10001")
    void orderValidation() {
        String c1 = login("customer1");
        String admin = login("admin");
        String c2 = login("customer2");

        assertEquals(50002, fail("POST", "/orders", 400, c1, map("items", List.of(), "addressId", 1)).code());
        assertEquals(50002, fail("POST", "/orders", 400, c1, map("addressId", 1)).code());
        assertEquals(50011, fail("POST", "/orders", 400, c1, map("items", List.of(map("dishId", 1, "quantity", 0)), "addressId", 1)).code());
        assertEquals(50011, fail("POST", "/orders", 400, c1, map("items", List.of(map("dishId", 1, "quantity", 100)), "addressId", 1)).code());
        assertEquals(50011, fail("POST", "/orders", 400, c1, map("items", List.of(map("dishId", 1)), "addressId", 1)).code());
        assertEquals(50005, fail("POST", "/orders", 400, c1, map("items", List.of(map("dishId", 1, "quantity", 1)), "addressId", 3)).code());
        assertEquals(50005, fail("POST", "/orders", 400, c1, map("items", List.of(map("dishId", 1, "quantity", 1)), "addressId", 99999)).code());
        assertEquals(50005, fail("POST", "/orders", 400, c1, map("items", List.of(map("dishId", 1, "quantity", 1)))).code());
        assertEquals(50003, fail("POST", "/orders", 409, c1, map("items", List.of(map("dishId", 8, "quantity", 1)), "addressId", 1)).code());
        assertEquals(50003, fail("POST", "/orders", 409, c1, map("items", List.of(map("dishId", 9, "quantity", 1)), "addressId", 1)).code());
        assertEquals(50003, fail("POST", "/orders", 409, c1, map("items", List.of(map("dishId", 9999, "quantity", 1)), "addressId", 1)).code());
        assertEquals(50003, fail("POST", "/orders", 409, c1, map("items", List.of(map("dishId", 10, "quantity", 1)), "addressId", 1)).code());

        // 跨商家：先让 merchant2 通过并上架 dish10
        post("/admin/merchants/2/audit", admin, map("approved", true));
        post("/admin/dishes/10/audit", admin, map("approved", true));
        patch("/merchant/dishes/10/status", login("merchant2"), map("status", "ON_SALE"));
        assertEquals(50004, fail("POST", "/orders", 400, c1, map("items", List.of(
                map("dishId", 1, "quantity", 1), map("dishId", 10, "quantity", 1)), "addressId", 1)).code());
        // 商家通过审核且菜品上架后，dish10 可单独下单
        JsonNode m2Order = post("/orders", c1, map("items", List.of(map("dishId", 10, "quantity", 1)), "addressId", 1));
        assertEquals(2, m2Order.get("merchantId").asInt());
        assertEquals("巷口热卤·西区店", m2Order.get("merchantName").asText());
        assertNumber(m2Order.get("totalAmount"), 15.0);
        assertEquals(10001, fail("POST", "/orders", 400, c1, map("items", List.of(map("dishId", 1, "quantity", 1)),
                "addressId", 1, "remark", "x".repeat(201))).code());
        assertEquals(10001, fail("POST", "/orders", 400, c1, map("items", List.of(map("dishId", 1, "quantity", 1)),
                "addressId", 1, "requestId", "r".repeat(65))).code());
        // 角色与归属
        assertEquals(30002, fail("POST", "/orders", 403, admin, map("items", List.of(map("dishId", 1, "quantity", 1)), "addressId", 1)).code());
        // 同一菜品合并数量
        JsonNode merged = post("/orders", c1, map("items", List.of(
                map("dishId", 1, "quantity", 1), map("dishId", 1, "quantity", 2)), "addressId", 1));
        assertEquals(1, merged.get("items").size());
        assertEquals(3, merged.get("items").get(0).get("quantity").asInt());
        assertEquals(3, merged.get("itemCount").asInt());
        assertNumber(merged.get("productAmount"), 80.40);
        assertEquals(1950, merged.get("totalWeightGrams").asInt());
        // 空 requestId 可重复使用，不会互相幂等
        JsonNode o1 = post("/orders", c2, map("items", List.of(map("dishId", 1, "quantity", 1)), "addressId", 3, "requestId", ""));
        JsonNode o2 = post("/orders", c2, map("items", List.of(map("dishId", 1, "quantity", 1)), "addressId", 3, "requestId", ""));
        assertTrue(o1.get("id").asLong() != o2.get("id").asLong());
    }

    @Test
    @DisplayName("商家履约：接单/拒单/出餐、非法重复 50001、拒单必填原因、越权 30001/30002、订单统计")
    void merchantOrderFlow() {
        String admin = login("admin");
        String c1 = login("customer1");
        String c2 = login("customer2");
        String m1 = login("merchant1");
        String m2 = login("merchant2");
        post("/admin/merchants/2/audit", admin, map("approved", true));

        JsonNode order = post("/orders", c1, map("items", List.of(map("dishId", 3, "quantity", 1)),
                "addressId", 1, "requestId", "flow-001"));
        long orderId = order.get("id").asLong();

        // 越权与角色
        assertEquals(30001, fail("POST", "/merchant/orders/" + orderId + "/accept", 403, m2, null).code());
        assertEquals(30002, fail("POST", "/merchant/orders/" + orderId + "/accept", 403, c1, null).code());
        assertEquals(50000, fail("POST", "/merchant/orders/99999/accept", 404, m1, null).code());
        // 未接单不可出餐、不可拒单越权
        assertEquals(50001, fail("POST", "/merchant/orders/" + orderId + "/ready", 409, m1, null).code());

        JsonNode accepted = post("/merchant/orders/" + orderId + "/accept", m1, null);
        assertEquals("ACCEPTED", accepted.get("status").asText());
        assertNotNull(accepted.get("acceptedAt").asText());
        assertEquals("ORDER_ACCEPTED", accepted.get("timeline").get(accepted.get("timeline").size() - 1).get("event").asText());
        assertEquals("MERCHANT", accepted.get("timeline").get(accepted.get("timeline").size() - 1).get("operatorRole").asText());
        assertEquals(50001, fail("POST", "/merchant/orders/" + orderId + "/accept", 409, m1, null).code());
        assertEquals(50001, fail("POST", "/merchant/orders/" + orderId + "/reject", 409, m1, map("reason", "太晚")).code());
        assertEquals(30001, fail("POST", "/merchant/orders/" + orderId + "/ready", 403, m2, null).code());

        // 出餐 → READY
        JsonNode ready = post("/merchant/orders/" + orderId + "/ready", m1, null);
        assertEquals("READY", ready.get("status").asText());
        assertNotNull(ready.get("readyAt").asText());
        assertEquals("ORDER_READY", ready.get("timeline").get(ready.get("timeline").size() - 1).get("event").asText());
        assertEquals(50001, fail("POST", "/merchant/orders/" + orderId + "/ready", 409, m1, null).code());
        assertEquals(30001, fail("POST", "/merchant/orders/" + orderId + "/accept", 403, m2, null).code());
        // 顾客非法状态操作
        assertEquals(50001, fail("POST", "/orders/" + orderId + "/confirm", 409, c1, null).code());
        assertEquals(90001, fail("POST", "/orders/" + orderId + "/review", 409, c1, map("rating", 5)).code());

        // 拒单流：第二个订单
        JsonNode order2 = post("/orders", c1, map("items", List.of(map("dishId", 1, "quantity", 1)), "addressId", 1));
        long order2Id = order2.get("id").asLong();
        assertEquals(10001, fail("POST", "/merchant/orders/" + order2Id + "/reject", 400, m1, map()).code());
        assertEquals(10001, fail("POST", "/merchant/orders/" + order2Id + "/reject", 400, m1, map("reason", "   ")).code());
        assertEquals(10001, fail("POST", "/merchant/orders/" + order2Id + "/reject", 400, m1,
                map("reason", "x".repeat(201))).code());
        JsonNode rejected = post("/merchant/orders/" + order2Id + "/reject", m1, map("reason", "今日售罄"));
        assertEquals("CANCELLED", rejected.get("status").asText());
        assertEquals("今日售罄", rejected.get("cancelReason").asText());
        assertNotNull(rejected.get("cancelledAt").asText());
        assertTrue(rejected.get("refundNo").asText().startsWith("REFUND-"));
        assertEquals("ORDER_REJECTED", rejected.get("timeline").get(rejected.get("timeline").size() - 1).get("event").asText());
        assertEquals(50001, fail("POST", "/merchant/orders/" + order2Id + "/accept", 409, m1, null).code());
        assertEquals(50006, fail("POST", "/orders/" + order2Id + "/cancel", 409, c1, map("reason", "再取消")).code());

        // 商家列表与统计
        JsonNode stats = get("/merchant/orders/stats", m1);
        assertEquals(10, stats.size());
        for (String key : List.of("WAIT_ACCEPT", "ACCEPTED", "READY", "ASSIGNED", "DELIVERING",
                "DELIVERED", "COMPLETED", "CANCELLED", "EXCEPTION", "total")) {
            assertTrue(stats.has(key), "stats 缺 " + key);
        }
        // seed 17 + 本用例新建 2 单 = 19；新单1 已 READY，新单2 已拒单 CANCELLED；WAIT_ACCEPT 仍只有种子订单 1
        assertEquals(19, stats.get("total").asLong());
        assertEquals(1, stats.get("WAIT_ACCEPT").asLong());
        assertEquals(1, stats.get("ACCEPTED").asLong());
        assertEquals(5, stats.get("READY").asLong());
        assertEquals(3, stats.get("CANCELLED").asLong());
        assertEquals(19, get("/merchant/orders?page=1&size=50", m1).get("total").asInt());
        JsonNode readyPage = get("/merchant/orders?status=READY&page=1&size=50", m1);
        assertTrue(readyPage.get("total").asInt() >= 5);
        for (JsonNode item : readyPage.get("items")) {
            assertEquals("READY", item.get("status").asText());
            assertEquals(1, item.get("merchantId").asInt());
        }
        JsonNode byNo = get("/merchant/orders?keyword=" + rejected.get("orderNo").asText(), m1);
        assertEquals(1, byNo.get("total").asInt());
        assertEquals(order2Id, byNo.get("items").get(0).get("id").asLong());
        // 商家2 看不到本店订单
        assertEquals(0, get("/merchant/orders", m2).get("total").asInt());
        assertEquals(0, get("/merchant/orders/stats", m2).get("total").asLong());
        assertEquals(30001, fail("GET", "/orders/" + orderId, 403, m2, null).code());
    }

    @Test
    @DisplayName("确认收货：仅本人 DELIVERED、重复 50010；评价：仅 COMPLETED、一次、评分/标签校验、摘要与管理员查询")
    void confirmAndReviewFlow() {
        String c1 = login("customer1");
        String c2 = login("customer2");
        String m1 = login("merchant1");
        String admin = login("admin");

        // 他人不能确认；本人确认 DELIVERED(订单8) → COMPLETED
        assertEquals(30001, fail("POST", "/orders/8/confirm", 403, c2, null).code());
        JsonNode confirmed = post("/orders/8/confirm", c1, null);
        assertEquals("COMPLETED", confirmed.get("status").asText());
        assertNotNull(confirmed.get("completedAt").asText());
        assertEquals("ORDER_CONFIRMED", confirmed.get("timeline").get(confirmed.get("timeline").size() - 1).get("event").asText());
        assertTrue(confirmed.get("availableActions").get("review").asBoolean());
        assertFalse(confirmed.get("availableActions").get("confirmReceipt").asBoolean());
        assertEquals(50010, fail("POST", "/orders/8/confirm", 409, c1, null).code());
        assertEquals(50001, fail("POST", "/orders/1/confirm", 409, c1, null).code());
        assertEquals(50001, fail("POST", "/orders/10/confirm", 409, c2, null).code());
        assertEquals(50001, fail("POST", "/orders/11/confirm", 409, c1, null).code());

        // 评价校验
        assertEquals(90001, fail("POST", "/orders/7/review", 409, c2, map("rating", 5)).code());
        assertEquals(30001, fail("POST", "/orders/8/review", 403, c2, map("rating", 5)).code());
        assertEquals(90002, fail("POST", "/orders/8/review", 400, c1, map("rating", 6)).code());
        assertEquals(90002, fail("POST", "/orders/8/review", 400, c1, map("rating", 0)).code());
        assertEquals(90002, fail("POST", "/orders/8/review", 400, c1, map("content", "无评分")).code());
        assertEquals(10001, fail("POST", "/orders/8/review", 400, c1, map("rating", 5, "content", "x".repeat(501))).code());
        assertEquals(10001, fail("POST", "/orders/8/review", 400, c1, map("rating", 5,
                "tags", List.of("1", "2", "3", "4", "5", "6"))).code());
        assertEquals(10001, fail("POST", "/orders/8/review", 400, c1, map("rating", 5,
                "tags", List.of("标签".repeat(11)))).code());
        assertEquals(10001, fail("POST", "/orders/8/review", 400, c1, map("rating", 5, "tags", List.of("含,逗号"))).code());

        // 有效评价
        JsonNode review = post("/orders/8/review", c1, map("rating", 5, "content", "配送很稳，餐品完好。",
                "tags", List.of("准时送达", "包装完好")));
        assertEquals(8, review.get("orderId").asInt());
        assertEquals(review.get("orderNo").asText(), get("/orders/8", c1).get("orderNo").asText());
        assertEquals(5, review.get("rating").asInt());
        assertEquals("配送很稳，餐品完好。", review.get("content").asText());
        assertEquals("林小满", review.get("userNickname").asText());
        assertEquals("云栈轻食·东区店", review.get("merchantName").asText());
        assertEquals(2, review.get("tags").size());
        assertEquals("准时送达", review.get("tags").get(0).asText());
        assertEquals("准时送达,包装完好", dbString("SELECT tags FROM review WHERE order_id=8"));
        // 重复评价 90000（无论评分是否合法）；种子订单 9 已评价
        assertEquals(90000, fail("POST", "/orders/8/review", 409, c1, map("rating", 4)).code());
        assertEquals(90000, fail("POST", "/orders/9/review", 409, c2, map("rating", 4)).code());

        JsonNode detail = get("/orders/8", c1);
        assertTrue(detail.get("reviewed").asBoolean());
        assertEquals(5, detail.get("review").get("rating").asInt());
        assertEquals(2, detail.get("review").get("tags").size());
        assertFalse(detail.get("availableActions").get("review").asBoolean());

        // 商家评价摘要：seed 三条（5,4,4）+ 新评 5 → 均分 4.5，共 4 条，5→1 分布 [2,2,0,0,0]
        JsonNode summary = get("/merchant/reviews/summary", m1);
        assertEquals(4, summary.get("reviewCount").asInt());
        assertNumber(summary.get("averageRating"), 4.5);
        JsonNode dist = summary.get("ratingDistribution");
        assertEquals(5, dist.size());
        assertEquals(5, dist.get(0).get("rating").asInt());
        assertEquals(2, dist.get(0).get("count").asInt());
        assertEquals(4, dist.get(1).get("rating").asInt());
        assertEquals(2, dist.get(1).get("count").asInt());
        assertEquals(0, dist.get(4).get("count").asInt());

        JsonNode merchantReviews = get("/merchant/reviews?page=1&size=10", m1);
        assertEquals(4, merchantReviews.get("total").asInt());
        for (JsonNode entry : merchantReviews.get("items")) {
            assertTrue(entry.get("orderId").isNull());
            assertTrue(entry.get("orderNo").isNull());
            assertTrue(entry.get("userId").isNull());
            assertEquals("匿名顾客", entry.get("userNickname").asText());
        }
        assertTrue(get("/orders/8", m1).get("review").isNull());
        assertEquals(5, merchantReviews.get("items").get(0).get("rating").asInt());
        assertTrue(merchantReviews.get("items").get(0).get("tags").isArray());

        // 管理员评价查询
        assertEquals(4, get("/admin/reviews?page=1&size=10", admin).get("total").asInt());
        assertEquals(2, get("/admin/reviews?rating=5", admin).get("total").asInt());
        assertEquals(2, get("/admin/reviews?rating=4", admin).get("total").asInt());
        assertEquals(2, get("/admin/reviews?merchantId=1&rating=4", admin).get("total").asInt());
        assertEquals(0, get("/admin/reviews?merchantId=2", admin).get("total").asInt());
        assertEquals(10001, fail("GET", "/admin/reviews?rating=9", 400, admin, null).code());
    }

    @Test
    @DisplayName("订单列表筛选、分页、状态分组、日期（上海自然日）、待派/进行中队列与商家统计")
    void orderListFiltersAndQueues() {
        String admin = login("admin");
        String c1 = login("customer1");
        String m1 = login("merchant1");
        String today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();
        String yesterday = LocalDate.now(ZoneId.of("Asia/Shanghai")).minusDays(1).toString();

        JsonNode all = get("/admin/orders", admin);
        assertEquals(17, all.get("total").asInt());
        assertEquals(10, all.get("items").size());
        assertEquals(1, all.get("page").asInt());
        assertEquals(10, all.get("size").asInt());
        assertEquals(2, all.get("pages").asInt());
        assertEquals(1, all.get("items").get(0).get("id").asInt());
        JsonNode page2 = get("/admin/orders?page=2&size=10", admin);
        assertEquals(7, page2.get("items").size());
        assertEquals(2, page2.get("page").asInt());
        assertEquals(2, page2.get("pages").asInt());
        assertEquals(17, get("/admin/orders?size=100", admin).get("items").size());

        JsonNode ready = get("/admin/orders?status=READY&page=1&size=20", admin);
        assertEquals(4, ready.get("total").asInt());
        for (JsonNode o : ready.get("items")) {
            assertEquals("READY", o.get("status").asText());
        }
        assertEquals(3, get("/admin/orders?statusGroup=CLOSED", admin).get("total").asInt());
        assertEquals(8, get("/admin/orders?statusGroup=ACTIVE", admin).get("total").asInt());
        JsonNode dispatchActive = get("/admin/orders?statusGroup=DISPATCH_ACTIVE", admin);
        assertEquals(2, dispatchActive.get("total").asInt());
        assertEquals(7, dispatchActive.get("items").get(0).get("id").asInt());
        assertEquals(8, dispatchActive.get("items").get(1).get("id").asInt());
        // status 精确匹配优先于 statusGroup
        assertEquals(4, get("/admin/orders?status=READY&statusGroup=CLOSED", admin).get("total").asInt());
        // 关键字、商家
        String no7 = dbString("SELECT order_no FROM orders WHERE id=7");
        assertEquals(1, get("/admin/orders?keyword=" + no7, admin).get("total").asInt());
        assertEquals(17, get("/admin/orders?merchantId=1", admin).get("total").asInt());
        assertEquals(0, get("/admin/orders?merchantId=2", admin).get("total").asInt());
        // 日期：上海自然日 [dateFrom 00:00, dateTo+1 00:00)
        assertEquals(9, get("/admin/orders?dateFrom=" + today + "&dateTo=" + today, admin).get("total").asInt());
        assertEquals(2, get("/admin/orders?dateFrom=" + yesterday + "&dateTo=" + yesterday, admin).get("total").asInt());
        assertEquals(11, get("/admin/orders?dateFrom=" + yesterday + "&dateTo=" + today, admin).get("total").asInt());
        assertEquals(10001, fail("GET", "/admin/orders?dateFrom=2099-01-01", 400, admin, null).code());
        assertEquals(10001, fail("GET", "/admin/orders?dateTo=2099-01-01", 400, admin, null).code());
        assertEquals(10001, fail("GET", "/admin/orders?dateFrom=" + today + "&dateTo=" + yesterday, 400, admin, null).code());
        assertEquals(10001, fail("GET", "/admin/orders?dateFrom=2026/12/20", 400, admin, null).code());

        // 消费者列表仅本人
        JsonNode mine = get("/orders?page=1&size=50", c1);
        assertEquals(8, mine.get("total").asInt());
        for (JsonNode o : mine.get("items")) {
            assertEquals(4, o.get("customerId").asInt());
        }
        assertEquals(4, get("/orders?statusGroup=ACTIVE", c1).get("total").asInt());
        assertEquals(3, get("/orders?statusGroup=COMPLETED", c1).get("total").asInt());
        assertEquals(1, get("/orders?statusGroup=CLOSED", c1).get("total").asInt());
        assertEquals(2, get("/orders?status=READY", c1).get("total").asInt());
        JsonNode minePage2 = get("/orders?size=5&page=2", c1);
        assertEquals(3, minePage2.get("items").size());
        assertEquals(8, minePage2.get("total").asInt());
        assertEquals(2, minePage2.get("pages").asInt());
        assertEquals(10001, fail("GET", "/orders?statusGroup=DISPATCH_ACTIVE", 400, c1, null).code());
        assertEquals(10001, fail("GET", "/orders?statusGroup=WRONG", 400, c1, null).code());

        // 待派队列：按 readyAt 升序 → 3,4,5,6
        JsonNode pending = get("/admin/dispatch/pending", admin);
        assertEquals(4, pending.size());
        List<Integer> pendingIds = new ArrayList<>();
        for (JsonNode o : pending) {
            pendingIds.add(o.get("id").asInt());
            assertEquals("READY", o.get("status").asText());
        }
        assertEquals(List.of(3, 4, 5, 6), pendingIds);
        // 进行中队列：种子订单 8（先派）与 7
        JsonNode active = get("/admin/dispatch/active", admin);
        assertEquals(2, active.size());
        List<Integer> activeIds = new ArrayList<>();
        for (JsonNode o : active) {
            activeIds.add(o.get("id").asInt());
            assertTrue(List.of("ASSIGNED", "DELIVERING", "DELIVERED").contains(o.get("status").asText()));
        }
        assertTrue(activeIds.contains(7) && activeIds.contains(8));

        // 商家统计与列表一致
        JsonNode stats = get("/merchant/orders/stats", m1);
        assertEquals(17, stats.get("total").asLong());
        assertEquals(1, stats.get("WAIT_ACCEPT").asLong());
        assertEquals(1, stats.get("ACCEPTED").asLong());
        assertEquals(4, stats.get("READY").asLong());
        assertEquals(1, stats.get("DELIVERING").asLong());
        assertEquals(1, stats.get("DELIVERED").asLong());
        assertEquals(6, stats.get("COMPLETED").asLong());
        assertEquals(2, stats.get("CANCELLED").asLong());
        assertEquals(1, stats.get("EXCEPTION").asLong());
        assertEquals(17, get("/merchant/orders?page=1&size=50", m1).get("total").asInt());
        assertEquals(3, get("/merchant/orders?statusGroup=CLOSED", m1).get("total").asInt());
    }

    private static List<Integer> ids(JsonNode array) {
        List<Integer> list = new ArrayList<>();
        for (JsonNode n : array) {
            list.add(n.get("id").asInt());
        }
        return list;
    }
}
