package com.winggo.controller.shared;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.common.TimeUtil;
import com.winggo.security.PublicAccess;
import com.winggo.service.CacheService;
import com.winggo.service.RedisAvailabilityGuard;
import com.winggo.vo.HealthVO;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 健康检查（A-01，公开）。
 *
 * <p>Redis 不可用时 HTTP 仍为 200 且 status=UP，仅 redis 字段为 DOWN；数据库异常不阻止响应。</p>
 */
@Slf4j
@RestController
@RequestMapping("/v1/health")
@RequiredArgsConstructor
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate redisTemplate;
    private final RedisAvailabilityGuard redisGuard;
    private final CacheService cacheService;

    /**
     * 健康检查：服务、数据库、Redis 状态与当前时间。
     *
     * @return 健康信息
     */
    @PublicAccess
    @GetMapping
    public Result<HealthVO> health() {
        HealthVO vo = new HealthVO();
        vo.setService("winggo-server");
        vo.setStatus("UP");
        vo.setTime(TimeUtil.now());
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            vo.setDatabase("UP");
        } catch (Exception e) {
            vo.setDatabase("DOWN");
            log.warn("健康检查：数据库不可用：{}", e.getMessage());
        }
        // 健康检查始终真实探测 Redis（不受失败退避窗口限制），以便及时报告恢复状态；
        // 探测结果同步给熔断保护：失败 → 开启退避窗口；恢复 → 清理降级期间可能遗留的旧缓存。
        try {
            redisTemplate.opsForValue().get("winggo:health:probe");
            vo.setRedis("UP");
            if (redisGuard.recordSuccess()) {
                cacheService.flushCachesOnRecovery();
            }
        } catch (Exception e) {
            redisGuard.recordFailure();
            vo.setRedis("DOWN");
            log.warn("健康检查：Redis 不可用（已降级）：{}", e.getMessage());
        }
        return Result.success(vo);
    }
}
