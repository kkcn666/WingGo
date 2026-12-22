package com.winggo.controller.admin;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.security.RequireRole;
import com.winggo.service.DashboardService;
import com.winggo.vo.DashboardVO;

import lombok.RequiredArgsConstructor;

/**
 * 管理员数据看板接口（I-01）。
 */
@RestController
@RequestMapping("/v1/admin/dashboard")
@RequireRole("ADMIN")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    /**
     * 看板聚合（I-01）：真实数据库聚合，Redis 30 秒短缓存，写入类操作后失效。
     *
     * @return 看板 VO
     */
    @GetMapping("/overview")
    public Result<DashboardVO> overview() {
        return Result.success(dashboardService.overview());
    }
}
