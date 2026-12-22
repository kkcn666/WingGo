package com.winggo.service;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import com.winggo.config.WinggoProperties;

import lombok.RequiredArgsConstructor;

/**
 * Redis 可用性熔断保护（用于故障降级时的快速失败，避免每个请求都等待 Redis 超时）。
 *
 * <p>背景：Redis 不可达时，Lettuce 每次命令都会等待 {@code spring.data.redis.timeout}（默认 500ms）才失败。
 * 订单详情等接口同时做“读缓存 + 回填缓存”，若每次失败都等满超时，单次请求会被放大到 ~2.4s。
 * 本类在检测到一次 Redis 失败后，在 {@code winggo.cache.redis-failure-backoff-ms}（默认 3000ms）窗口内
 * 直接跳过 Redis 访问（缓存读=未命中、缓存写=跳过、派单锁=降级放行），窗口结束后自动重试；
 * 任一 Redis 调用成功即恢复，并通知 {@link CacheService} 清理降级期间可能遗留的旧缓存。</p>
 *
 * <p>健康检查 {@code /health} 始终真实探测 Redis（不受本窗口限制），因此可及时报告恢复状态。</p>
 */
@Component
@RequiredArgsConstructor
public class RedisAvailabilityGuard {

    private final WinggoProperties properties;

    /** 降级窗口截止时间（epoch ms）；0 表示当前允许访问 Redis。 */
    private final AtomicLong unavailableUntil = new AtomicLong(0L);

    /**
     * 当前是否允许尝试访问 Redis。
     *
     * @return true 表示允许尝试；false 表示处于失败退避窗口内，应直接降级
     */
    public boolean allowAttempt() {
        return System.currentTimeMillis() >= unavailableUntil.get();
    }

    /**
     * 记录一次 Redis 访问失败，并开启失败退避窗口。
     */
    public void recordFailure() {
        long backoff = Math.max(0L, properties.getCache().getRedisFailureBackoffMs());
        unavailableUntil.set(System.currentTimeMillis() + backoff);
    }

    /**
     * 记录一次 Redis 访问成功并清除退避窗口。
     *
     * @return true 表示本次成功发生在之前的失败窗口之后（即 Redis 刚刚恢复），调用方应清理可能陈旧的缓存
     */
    public boolean recordSuccess() {
        long previous = unavailableUntil.getAndSet(0L);
        return previous != 0L;
    }

    /**
     * 当前是否处于失败退避窗口内（供诊断/日志使用）。
     *
     * @return true 表示降级中
     */
    public boolean isDegraded() {
        return System.currentTimeMillis() < unavailableUntil.get();
    }

    /**
     * 获取当前退避窗口配置（毫秒）。
     *
     * @return 退避毫秒数
     */
    public long backoffMs() {
        return Math.max(0L, properties.getCache().getRedisFailureBackoffMs());
    }
}
