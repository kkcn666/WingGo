package com.winggo.service;

import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winggo.config.WinggoProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Redis 缓存服务（Cache-Aside + 故障降级 + 失败退避/恢复清理）。
 *
 * <p>键规划：{@code winggo:order:detail:{orderId}}（30s）、{@code winggo:drone:realtime:{droneId}}（120s）、
 * {@code winggo:dashboard:overview}（30s）。MySQL 是唯一事实源：先提交数据库事务，再在
 * afterCommit 中删除缓存；Redis 任何读写失败仅记录 WARN 并降级查库，不阻断主流程。</p>
 *
 * <p>性能保护：Redis 不可达时，一次失败会把 {@link RedisAvailabilityGuard} 置为退避窗口
 * （默认 3s），窗口内不再尝试 Redis（直接查库/跳过回填），避免每个订单详情请求都等满
 * “读缓存超时 + 回填缓存超时”（约 2.4s）；窗口结束后自动重试，成功即恢复并清理降级期间
 * 可能遗留的旧缓存（防止已跳过失效的缓存被读到，TTL 之外多一层兜底）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CacheService {

    /** 订单详情缓存键前缀。 */
    public static final String KEY_ORDER_DETAIL = "winggo:order:detail:";

    /** 无人机实时投影缓存键前缀。 */
    public static final String KEY_DRONE_REALTIME = "winggo:drone:realtime:";

    /** 看板缓存键。 */
    public static final String KEY_DASHBOARD = "winggo:dashboard:overview";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final WinggoProperties properties;
    private final RedisAvailabilityGuard redisGuard;

    /**
     * 读取缓存并反序列化；未命中、Redis/JSON 异常或处于降级退避窗口时返回 null（调用方降级查库）。
     *
     * @param key  缓存键
     * @param type 目标类型
     * @param <T>  类型
     * @return 缓存对象或 null
     */
    public <T> T get(String key, Class<T> type) {
        if (!redisGuard.allowAttempt()) {
            return null;
        }
        String json;
        try {
            json = redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            redisGuard.recordFailure();
            log.warn("Redis 读取失败，降级查库（{}ms 内快速跳过后续 Redis 访问）key={}：{}",
                    redisGuard.backoffMs(), key, e.getMessage());
            return null;
        }
        if (redisGuard.recordSuccess()) {
            // Redis 刚恢复：降级期间可能有失效动作被跳过，主动清理旧缓存并让本次走数据库重建
            flushCachesOnRecovery();
            return null;
        }
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            log.warn("Redis 缓存反序列化失败，降级查库并删除该键 key={}：{}", key, e.getMessage());
            delete(key);
            return null;
        }
    }

    /**
     * 写入缓存（带 TTL）；Redis 异常仅告警并开启退避窗口。
     *
     * @param key        缓存键
     * @param value      缓存对象
     * @param ttlSeconds TTL（秒）
     */
    public void set(String key, Object value, long ttlSeconds) {
        if (!redisGuard.allowAttempt()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("缓存序列化失败，已忽略 key={}：{}", key, e.getMessage());
            return;
        }
        try {
            redisTemplate.opsForValue().set(key, json, Duration.ofSeconds(ttlSeconds));
            if (redisGuard.recordSuccess()) {
                flushCachesOnRecovery();
            }
        } catch (Exception e) {
            redisGuard.recordFailure();
            log.warn("Redis 写入失败，已忽略（{}ms 内快速跳过后续 Redis 访问）key={}：{}",
                    redisGuard.backoffMs(), key, e.getMessage());
        }
    }

    /**
     * 立即删除缓存键；Redis 异常仅告警并开启退避窗口。
     *
     * @param keys 缓存键
     */
    public void delete(String... keys) {
        if (keys == null || keys.length == 0) {
            return;
        }
        if (!redisGuard.allowAttempt()) {
            // 降级窗口内跳过；Redis 恢复时会统一清理降级期间可能遗留的旧缓存
            return;
        }
        try {
            redisTemplate.delete(Arrays.asList(keys));
            if (redisGuard.recordSuccess()) {
                flushCachesOnRecovery();
            }
        } catch (Exception e) {
            redisGuard.recordFailure();
            log.warn("Redis 删除失败，已忽略（{}ms 内快速跳过后续 Redis 访问）keys={}：{}",
                    redisGuard.backoffMs(), Arrays.toString(keys), e.getMessage());
        }
    }

    /**
     * 按模式删除缓存键（仅用于兜底清理，主路径使用精确键）。
     *
     * @param pattern 模式
     */
    public void deleteByPattern(String pattern) {
        if (!redisGuard.allowAttempt()) {
            return;
        }
        try {
            Set<String> keys = redisTemplate.keys(pattern);
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
            if (redisGuard.recordSuccess()) {
                flushCachesOnRecovery();
            }
        } catch (Exception e) {
            redisGuard.recordFailure();
            log.warn("Redis 按模式删除失败，已忽略（{}ms 内快速跳过后续 Redis 访问）pattern={}：{}",
                    redisGuard.backoffMs(), pattern, e.getMessage());
        }
    }

    /**
     * Redis 从故障中恢复后清理本应用的缓存键（不包含派单锁键），避免降级窗口内被跳过的失效动作
     * 留下旧快照。清理失败则重新进入退避窗口，最终由 TTL 兜底。
     */
    public void flushCachesOnRecovery() {
        try {
            Set<String> keys = new LinkedHashSet<>();
            for (String pattern : List.of(KEY_ORDER_DETAIL + "*", KEY_DRONE_REALTIME + "*", KEY_DASHBOARD)) {
                Set<String> found = redisTemplate.keys(pattern);
                if (found != null) {
                    keys.addAll(found);
                }
            }
            if (!keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
            log.info("Redis 已恢复：已清理降级期间可能遗留的缓存键 {} 个", keys.size());
        } catch (Exception e) {
            redisGuard.recordFailure();
            log.warn("Redis 恢复后清理缓存失败（将由 TTL 兜底）：{}", e.getMessage());
        }
    }

    /**
     * 事务提交后执行缓存失效；无事务时立即执行。避免“先删缓存、后提交”导致脏缓存回填。
     *
     * @param action 失效动作
     */
    public void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    /**
     * 失效订单详情缓存。
     *
     * @param orderId 订单 id
     */
    public void evictOrderDetail(Long orderId) {
        if (orderId != null) {
            afterCommit(() -> delete(KEY_ORDER_DETAIL + orderId));
        }
    }

    /**
     * 失效无人机实时投影缓存。
     *
     * @param droneId 无人机 id
     */
    public void evictDroneRealtime(Long droneId) {
        if (droneId != null) {
            afterCommit(() -> delete(KEY_DRONE_REALTIME + droneId));
        }
    }

    /**
     * 失效看板缓存。
     */
    public void evictDashboard() {
        afterCommit(() -> delete(KEY_DASHBOARD));
    }

    /**
     * 同时失效订单详情、无人机实时投影与看板缓存。
     *
     * @param orderId 订单 id，可空
     * @param droneId 无人机 id，可空
     */
    public void evictOrderAndDrone(Long orderId, Long droneId) {
        afterCommit(() -> {
            if (orderId != null) {
                delete(KEY_ORDER_DETAIL + orderId);
            }
            if (droneId != null) {
                delete(KEY_DRONE_REALTIME + droneId);
            }
            delete(KEY_DASHBOARD);
        });
    }

    /**
     * 获取配置的订单详情缓存 TTL（秒）。
     *
     * @return TTL 秒数
     */
    public long orderDetailTtlSeconds() {
        return properties.getCache().getOrderDetailTtlSeconds();
    }

    /**
     * 获取配置的无人机实时缓存 TTL（秒）。
     *
     * @return TTL 秒数
     */
    public long droneRealtimeTtlSeconds() {
        return properties.getCache().getDroneRealtimeTtlSeconds();
    }

    /**
     * 获取配置的看板缓存 TTL（秒）。
     *
     * @return TTL 秒数
     */
    public long dashboardTtlSeconds() {
        return properties.getCache().getDashboardTtlSeconds();
    }
}
