package com.winggo.support;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Set;

import javax.sql.DataSource;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * 测试数据库夹具：只对 winggo_test 执行 schema.sql + seed.sql，保证每个用例从同一份种子出发；
 * 绝不允许对 winggo 演示库执行任何写操作。
 */
public final class DatabaseFixture {

    private static final String[] TABLES = {
            "status_transition_log", "delivery_exception", "review", "trace_point", "delivery_task",
            "order_item", "orders", "drone", "drone_nest", "dish", "dish_category", "merchant",
            "consumer_address", "sys_user"
    };

    private DatabaseFixture() {
    }

    /**
     * 重建 winggo_test 全部业务表并载入 seed.sql；随后清理本应用的 Redis 键。
     *
     * @param dataSource 数据源
     * @param redis      Redis 模板（可为不可用状态，清理失败忽略）
     */
    public static void reset(DataSource dataSource, StringRedisTemplate redis) {
        String catalog;
        try (Connection connection = dataSource.getConnection()) {
            catalog = connection.getCatalog();
        } catch (Exception e) {
            throw new IllegalStateException("无法读取测试数据库名", e);
        }
        if (!"winggo_test".equals(catalog)) {
            throw new IllegalStateException("测试只允许连接 winggo_test，当前连接库为：" + catalog);
        }
        String schema = readScript("schema.sql", catalog);
        String seed = readScript("seed.sql", catalog);
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(true);
            ScriptUtils.executeSqlScript(connection,
                    new EncodedResource(new ByteArrayResource(schema.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8));
            ScriptUtils.executeSqlScript(connection,
                    new EncodedResource(new ByteArrayResource(seed.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("初始化 winggo_test 失败：" + e.getMessage(), e);
        }
        clearRedis(redis);
    }

    /**
     * 清空全部业务表（保留表结构），用于看板空数据用例。
     *
     * @param jdbc  JdbcTemplate
     * @param redis Redis 模板
     */
    public static void truncateAll(JdbcTemplate jdbc, StringRedisTemplate redis) {
        jdbc.execute("SET FOREIGN_KEY_CHECKS = 0");
        try {
            for (String table : TABLES) {
                jdbc.execute("TRUNCATE TABLE " + table);
            }
        } finally {
            jdbc.execute("SET FOREIGN_KEY_CHECKS = 1");
        }
        clearRedis(redis);
    }

    /**
     * 清理本应用命名空间下的 Redis 键（winggo:*）。
     *
     * @param redis Redis 模板
     */
    public static void clearRedis(StringRedisTemplate redis) {
        try {
            Set<String> keys = redis.keys("winggo:*");
            if (keys != null && !keys.isEmpty()) {
                redis.delete(keys);
            }
        } catch (RuntimeException ignored) {
            // Redis 降级测试场景：不可用时忽略清理
        }
    }

    /**
     * 读取并改写 SQL 脚本：去掉 CREATE DATABASE，并把 USE winggo 改为当前测试库。
     *
     * @param name   脚本文件名
     * @param catalog 当前数据库名（必须为 winggo_test）
     * @return 改写后的 SQL
     */
    private static String readScript(String name, String catalog) {
        Path path = Path.of("..", "..", "database", name);
        if (!Files.exists(path)) {
            path = Path.of("database", name);
        }
        if (!Files.exists(path)) {
            throw new IllegalStateException("找不到数据库脚本 " + name + "（cwd=" + Path.of("").toAbsolutePath() + "）");
        }
        try {
            String sql = Files.readString(path, StandardCharsets.UTF_8);
            sql = sql.replaceAll("(?is)CREATE DATABASE[^;]*;", "");
            sql = sql.replaceAll("(?im)^\\s*USE\\s+winggo\\s*;", "USE " + catalog + ";");
            return sql;
        } catch (Exception e) {
            throw new IllegalStateException("读取数据库脚本失败：" + path, e);
        }
    }
}
