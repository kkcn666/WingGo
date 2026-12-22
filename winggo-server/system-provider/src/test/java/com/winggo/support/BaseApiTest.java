package com.winggo.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 接口集成测试基类：真实启动 Spring Boot（随机端口）+ 真实 MySQL（winggo_test）+ 真实 Redis。
 *
 * <p>每个用例前重建 winggo_test 表并载入 seed.sql，同时清理 winggo:* Redis 键，保证可重复运行。</p>
 */
@ActiveProfiles("test")
public abstract class BaseApiTest {

    protected static final ObjectMapper JSON = new ObjectMapper();

    protected static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    protected int port;

    @Autowired
    protected DataSource dataSource;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate stringRedisTemplate;

    /**
     * 每个用例前重置 winggo_test + 清理 Redis 键。
     */
    @BeforeEach
    void resetDatabase() {
        DatabaseFixture.reset(dataSource, stringRedisTemplate);
    }

    /**
     * 接口基础地址（真实 HTTP，context-path=/api）。
     *
     * @return base URL
     */
    protected String baseUrl() {
        return "http://127.0.0.1:" + port + "/api/v1";
    }

    /**
     * HTTP 调用结果。
     *
     * @param status HTTP 状态码
     * @param body   响应 JSON（可能为 null）
     * @param raw    原始响应文本
     */
    public record Api(int status, JsonNode body, String raw) {

        /**
         * 响应 data 节点。
         *
         * @return data 节点
         */
        public JsonNode data() {
            return body == null ? null : body.get("data");
        }

        /**
         * 业务码。
         *
         * @return code
         */
        public int code() {
            return body == null ? -1 : body.path("code").asInt(-1);
        }

        /**
         * 失败 message。
         *
         * @return message
         */
        public String message() {
            return body == null ? null : body.path("message").asText(null);
        }
    }

    /**
     * 构造 HTTP 请求。
     *
     * @param method HTTP 方法
     * @param path   相对 /api/v1 的路径
     * @param token  Bearer Token（可空）
     * @param body   请求体（可空）
     * @return HttpRequest
     */
    protected HttpRequest buildRequest(String method, String path, String token, Object body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl() + encodeQuery(path)))
                    .timeout(Duration.ofSeconds(30));
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            if (body != null) {
                builder.header("Content-Type", "application/json");
                builder.method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body), StandardCharsets.UTF_8));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            return builder.build();
        } catch (Exception e) {
            throw new IllegalStateException("构造请求失败", e);
        }
    }

    /**
     * 对查询串做 URL 编码（中文关键字、空格等），路径部分保持不变。
     *
     * @param path 原始路径（可含查询串）
     * @return 可安全用于 URI.create 的路径
     */
    protected String encodeQuery(String path) {
        int q = path.indexOf('?');
        if (q < 0) {
            return path;
        }
        StringBuilder sb = new StringBuilder(path.substring(0, q)).append('?');
        String[] pairs = path.substring(q + 1).split("&");
        for (int i = 0; i < pairs.length; i++) {
            String pair = pairs[i];
            int eq = pair.indexOf('=');
            if (i > 0) {
                sb.append('&');
            }
            if (eq < 0) {
                sb.append(pair);
            } else {
                sb.append(pair, 0, eq).append('=')
                        .append(URLEncoder.encode(pair.substring(eq + 1), StandardCharsets.UTF_8).replace("+", "%20"));
            }
        }
        return sb.toString();
    }

    /**
     * 解析响应。
     *
     * @param response HttpResponse
     * @return Api
     */
    protected Api parse(HttpResponse<String> response) {
        String raw = response.body();
        JsonNode json = null;
        if (raw != null && !raw.isBlank()) {
            try {
                json = JSON.readTree(raw);
            } catch (Exception e) {
                throw new AssertionError("响应不是合法 JSON（HTTP " + response.statusCode() + "）：" + raw, e);
            }
        }
        return new Api(response.statusCode(), json, raw);
    }

    /**
     * 同步调用；网络异常直接失败。
     *
     * @param method 方法
     * @param path   路径
     * @param token  Token
     * @param body   请求体
     * @return Api
     */
    protected Api request(String method, String path, String token, Object body) {
        try {
            return parse(HTTP.send(buildRequest(method, path, token, body), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new AssertionError(method + " " + path + " 请求失败：" + e, e);
        }
    }

    /**
     * 异步调用（并发测试用）。
     *
     * @param method 方法
     * @param path   路径
     * @param token  Token
     * @param body   请求体
     * @return 异步结果
     */
    protected CompletableFuture<Api> requestAsync(String method, String path, String token, Object body) {
        return HTTP.sendAsync(buildRequest(method, path, token, body), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(this::parse);
    }

    /**
     * 断言 2xx 且 code=0，返回 data。
     *
     * @param method 方法
     * @param path   路径
     * @param token  Token
     * @param body   请求体
     * @return data 节点
     */
    protected JsonNode ok(String method, String path, String token, Object body) {
        Api api = request(method, path, token, body);
        String detail = method + " " + path + " -> HTTP " + api.status() + " " + api.raw();
        assertTrue(api.status() >= 200 && api.status() < 300, "预期 2xx：" + detail);
        assertNotNull(api.body(), "响应为空：" + detail);
        assertEquals(0, api.code(), "预期 code=0：" + detail);
        return api.data();
    }

    /**
     * 断言失败：HTTP 状态与业务码（code!=0），返回 Api。
     *
     * @param method         方法
     * @param path           路径
     * @param expectedStatus 期望 HTTP 状态
     * @param token          Token
     * @param body           请求体
     * @return Api
     */
    protected Api fail(String method, String path, int expectedStatus, String token, Object body) {
        Api api = request(method, path, token, body);
        String detail = method + " " + path + " -> HTTP " + api.status() + " " + api.raw();
        assertEquals(expectedStatus, api.status(), "HTTP 状态不符：" + detail);
        assertNotNull(api.body(), "失败响应为空：" + detail);
        assertTrue(api.code() != 0, "失败响应 code 应为非 0：" + detail);
        assertNotNull(api.message(), "失败响应缺 message：" + detail);
        assertTrue(!api.message().isBlank(), "失败响应 message 为空：" + detail);
        assertTrue(!api.raw().contains("Exception"), "失败响应不应泄露异常堆栈：" + detail);
        return api;
    }

    /**
     * GET 成功。
     *
     * @param path  路径
     * @param token Token
     * @return data
     */
    protected JsonNode get(String path, String token) {
        return ok("GET", path, token, null);
    }

    /**
     * POST 成功。
     *
     * @param path  路径
     * @param token Token
     * @param body  请求体
     * @return data
     */
    protected JsonNode post(String path, String token, Object body) {
        return ok("POST", path, token, body);
    }

    /**
     * PUT 成功。
     *
     * @param path  路径
     * @param token Token
     * @param body  请求体
     * @return data
     */
    protected JsonNode put(String path, String token, Object body) {
        return ok("PUT", path, token, body);
    }

    /**
     * PATCH 成功。
     *
     * @param path  路径
     * @param token Token
     * @param body  请求体
     * @return data
     */
    protected JsonNode patch(String path, String token, Object body) {
        return ok("PATCH", path, token, body);
    }

    /**
     * DELETE 成功。
     *
     * @param path  路径
     * @param token Token
     * @return data
     */
    protected JsonNode delete(String path, String token) {
        return ok("DELETE", path, token, null);
    }

    /**
     * 登录（默认演示口令）。
     *
     * @param account 用户名或手机号
     * @return token
     */
    protected String login(String account) {
        return login(account, "WingGo@2026");
    }

    /**
     * 登录（自定义口令）。
     *
     * @param account  用户名或手机号
     * @param password 口令
     * @return token
     */
    protected String login(String account, String password) {
        JsonNode data = post("/auth/login", null, map("account", account, "password", password));
        assertNotNull(data, "登录响应缺 data");
        String token = data.path("token").asText(null);
        assertNotNull(token, "登录响应缺 token");
        return token;
    }

    /**
     * 注册新消费者并返回登录 token。
     *
     * @param username 用户名
     * @param phone    手机号
     * @return token
     */
    protected String registerAndLogin(String username, String phone) {
        String password = "Test@12345";
        JsonNode auth = post("/auth/register", null, map("username", username, "phone", phone, "password", password));
        return auth.path("token").asText();
    }

    /**
     * 构造有序 Map（JSON 请求体）。
     *
     * @param keyValues 交替的 key/value
     * @return Map
     */
    protected Map<String, Object> map(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        return map;
    }

    /**
     * 查询单个 long 值。
     *
     * @param sql  SQL
     * @param args 参数
     * @return long
     */
    protected long dbLong(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    /**
     * 查询单个字符串。
     *
     * @param sql  SQL
     * @param args 参数
     * @return 字符串
     */
    protected String dbString(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    /**
     * 给数字节点做宽松比较（JSON 数字可能是 int/long/double）。
     *
     * @param node     节点
     * @param expected 期望值
     */
    protected void assertNumber(JsonNode node, double expected) {
        assertNotNull(node, "数值节点为空");
        assertTrue(node.isNumber(), "不是数值：" + node);
        assertEquals(expected, node.asDouble(), 0.0001, "数值不符：" + node);
    }
}
