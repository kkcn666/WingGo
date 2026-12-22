package com.winggo.service;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import com.winggo.config.WinggoProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 派单短锁：Redis {@code SET NX PX} + token 比对 Lua 释放。
 *
 * <p>锁键：{@code winggo:lock:dispatch:order:{orderId}}，TTL 取 {@code winggo.dispatch.lock-ttl-ms}。
 * Redis 不可用时降级为纯数据库条件更新（返回 acquired=true、token=null、degraded=true），不阻断主流程。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisLockService {

    /** 派单锁键前缀。 */
    public static final String KEY_DISPATCH_LOCK = "winggo:lock:dispatch:order:";

    /** 释放锁 Lua：仅当值等于持有者 token 时才删除，避免误删他人锁。 */
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redisTemplate;
    private final WinggoProperties properties;
    private final RedisAvailabilityGuard redisGuard;
    private final CacheService cacheService;

    /**
     * 尝试获取订单级派单锁。
     *
     * <p>Redis 处于失败退避窗口时不发起网络访问，直接降级为纯数据库条件更新；真实失败时
     * 记录失败并开启退避窗口，避免后续派单请求反复等待 Redis 超时。</p>
     *
     * @param key 锁键（含订单 id）
     * @return 锁结果：acquired=false 表示锁被占用；degraded=true 表示 Redis 不可用已降级放行
     */
    public LockToken tryLock(String key) {
        if (!redisGuard.allowAttempt()) {
            return new LockToken(key, null, true);
        }
        long ttlMs = Math.max(500L, properties.getDispatch().getLockTtlMs());
        String token = UUID.randomUUID().toString();
        try {
            Boolean ok = redisTemplate.opsForValue().setIfAbsent(key, token, Duration.ofMillis(ttlMs));
            if (redisGuard.recordSuccess()) {
                cacheService.flushCachesOnRecovery();
            }
            if (Boolean.TRUE.equals(ok)) {
                return new LockToken(key, token, false);
            }
            return new LockToken(key, null, false);
        } catch (RuntimeException e) {
            redisGuard.recordFailure();
            log.warn("Redis 派单锁不可用，降级为纯数据库条件更新（{}ms 内快速降级）：{}",
                    redisGuard.backoffMs(), e.getMessage());
            return new LockToken(key, null, true);
        }
    }

    /**
     * 释放锁：仅比对 token 相等才删除；Redis 异常仅告警。
     *
     * @param lock 锁令牌（可为 null）
     */
    public void unlock(LockToken lock) {
        if (lock == null || lock.token() == null) {
            return;
        }
        try {
            redisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(lock.key()), lock.token());
            if (redisGuard.recordSuccess()) {
                cacheService.flushCachesOnRecovery();
            }
        } catch (RuntimeException e) {
            redisGuard.recordFailure();
            log.warn("Redis 派单锁释放失败（将由 TTL 自动过期）：{}", e.getMessage());
        }
    }

    /**
     * 获取当前配置的锁 TTL（毫秒）。
     *
     * @return TTL 毫秒
     */
    public long lockTtlMs() {
        return properties.getDispatch().getLockTtlMs();
    }

    /**
     * 锁令牌。
     *
     * @param key      锁键
     * @param token    持有者令牌（degraded 或未获取时为 null）
     * @param degraded 是否因 Redis 不可用而降级
     */
    public record LockToken(String key, String token, boolean degraded) {

        /**
         * 是否可继续执行派单（成功获取锁或降级）。
         *
         * @return true 表示可以继续
         */
        public boolean acquired() {
            return degraded || token != null;
        }

        /**
         * 是否被其他请求占用。
         *
         * @return true 表示锁被占用
         */
        public boolean busy() {
            return !degraded && token == null;
        }
    }
}
