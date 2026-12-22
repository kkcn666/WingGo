package com.winggo.config;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Data;

/**
 * 翼递 WingGo 业务配置（前缀 winggo）。
 *
 * <p>派单/耗电阈值、JWT 过期时间、缓存 TTL 与派单锁 TTL 均集中于此，不硬编码在业务代码中。</p>
 */
@Data
@ConfigurationProperties(prefix = "winggo")
public class WinggoProperties {

    /** JWT 配置。 */
    private Jwt jwt = new Jwt();

    /** 派单与耗电配置。 */
    private Dispatch dispatch = new Dispatch();

    /** 缓存 TTL 配置。 */
    private Cache cache = new Cache();

    /** 跨域配置。 */
    private Cors cors = new Cors();

    /**
     * JWT 配置。
     */
    @Data
    public static class Jwt {

        /** HS256 签名密钥（必须来自环境变量，至少 32 字节）。 */
        private String secret;

        /** 过期分钟数。 */
        private long expireMinutes = 720;
    }

    /**
     * 派单判定与耗电阈值配置。
     */
    @Data
    public static class Dispatch {

        /** 每 100 归一化坐标单位耗电 %。 */
        private BigDecimal energyPer100Units = new BigDecimal("2.5");

        /** 固定起飞耗电 %。 */
        private BigDecimal takeoffEnergyPercent = new BigDecimal("2.0");

        /** 固定降落耗电 %。 */
        private BigDecimal landingEnergyPercent = new BigDecimal("1.5");

        /** 安全余量 %。 */
        private BigDecimal safetyMarginPercent = new BigDecimal("8.0");

        /** 充电完成目标电量 %。 */
        private BigDecimal chargingTargetPercent = new BigDecimal("100.0");

        /** 派单短锁 TTL（毫秒）。 */
        private long lockTtlMs = 5000;
    }

    /**
     * 缓存 TTL 配置（秒）。
     */
    @Data
    public static class Cache {

        /** 订单详情缓存 TTL。 */
        private long orderDetailTtlSeconds = 30;

        /** 无人机实时投影缓存 TTL。 */
        private long droneRealtimeTtlSeconds = 120;

        /** 看板缓存 TTL。 */
        private long dashboardTtlSeconds = 30;

        /** Redis 访问失败后的快速降级退避窗口（毫秒）；窗口内跳过 Redis 直接查库，避免每个请求都等超时。 */
        private long redisFailureBackoffMs = 3000;
    }

    /**
     * 跨域配置。
     */
    @Data
    public static class Cors {

        /** 允许的来源模式（逗号分隔，默认 *）。 */
        private String allowedOriginPatterns = "*";
    }
}
