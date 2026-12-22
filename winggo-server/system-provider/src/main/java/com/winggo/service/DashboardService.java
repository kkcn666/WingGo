package com.winggo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.winggo.common.NumUtil;
import com.winggo.common.TimeUtil;
import com.winggo.common.enums.DroneStatus;
import com.winggo.common.enums.OrderStatus;
import com.winggo.mapper.StatsMapper;
import com.winggo.mapper.row.FleetSummaryRow;
import com.winggo.mapper.row.StatusCountRow;
import com.winggo.mapper.row.TopDishRow;
import com.winggo.mapper.row.TopMerchantRow;
import com.winggo.mapper.row.TrendRow;
import com.winggo.vo.DashboardVO;

import lombok.RequiredArgsConstructor;

/**
 * 数据看板服务（FR-07）：真实数据库聚合 + Redis 30 秒短缓存（Redis 故障时直接查库）。
 *
 * <p>口径（契约 v1.1）：statusDistribution 固定 9 项；fleetStatusDistribution 固定 6 项；
 * orderTrend 近 7 天含今日升序、缺失补 0（orderCount 按 created_at 新单数，completedCount 为这些单中
 * 当前 COMPLETED 的数量）；topMerchants/topDishes 仅统计有效订单（排除 CANCELLED/EXCEPTION）；
 * fleetSummary 按全部无人机统计（含停用机巢中的待命机）。</p>
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final StatsMapper statsMapper;
    private final CacheService cacheService;

    /**
     * 获取看板聚合（优先读缓存，未命中查库并回填）。
     *
     * @return 看板 VO
     */
    public DashboardVO overview() {
        DashboardVO cached = cacheService.get(CacheService.KEY_DASHBOARD, DashboardVO.class);
        if (cached != null) {
            return cached;
        }
        DashboardVO vo = compute();
        cacheService.set(CacheService.KEY_DASHBOARD, vo, cacheService.dashboardTtlSeconds());
        return vo;
    }

    /**
     * 直接从数据库计算看板数据。
     *
     * @return 看板 VO
     */
    public DashboardVO compute() {
        LocalDateTime now = TimeUtil.now();
        LocalDate today = TimeUtil.today();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime tomorrowStart = todayStart.plusDays(1);
        LocalDateTime trendStart = today.minusDays(6).atStartOfDay();

        DashboardVO vo = new DashboardVO();
        DashboardVO.Overview overview = new DashboardVO.Overview();

        long totalOrders = statsMapper.countOrders();
        overview.setTotalOrders(totalOrders);
        overview.setTodayOrders(statsMapper.countOrdersBetween(todayStart, tomorrowStart));

        Map<String, Long> orderCounts = new HashMap<>();
        for (StatusCountRow row : statsMapper.countOrdersByStatus()) {
            if (row.getStatus() != null) {
                orderCounts.put(row.getStatus(), row.getCnt() == null ? 0L : row.getCnt());
            }
        }
        long completed = orderCounts.getOrDefault(OrderStatus.COMPLETED.name(), 0L);
        long cancelled = orderCounts.getOrDefault(OrderStatus.CANCELLED.name(), 0L);
        long exception = orderCounts.getOrDefault(OrderStatus.EXCEPTION.name(), 0L);
        overview.setCompletedOrders(completed);
        overview.setCancelledOrders(cancelled);
        overview.setExceptionOrders(exception);
        overview.setCompletionRate(totalOrders == 0 ? new BigDecimal("0.0")
                : BigDecimal.valueOf(completed * 100L).divide(BigDecimal.valueOf(totalOrders), 1, RoundingMode.HALF_UP));
        BigDecimal turnover = statsMapper.sumValidTurnoverBetween(todayStart, tomorrowStart);
        overview.setTodaySimulatedTurnover(NumUtil.money(turnover));
        Double avgSeconds = statsMapper.averageDeliverySeconds();
        overview.setAverageDeliveryMinutes(avgSeconds == null ? new BigDecimal("0.0")
                : BigDecimal.valueOf(avgSeconds).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP));
        vo.setOverview(overview);

        // 订单状态分布：固定 9 项（缺省 0）
        List<DashboardVO.StatusCount> statusDistribution = new ArrayList<>();
        for (OrderStatus status : OrderStatus.values()) {
            DashboardVO.StatusCount item = new DashboardVO.StatusCount();
            item.setStatus(status.name());
            item.setLabel(status.getLabel());
            item.setCount(orderCounts.getOrDefault(status.name(), 0L));
            statusDistribution.add(item);
        }
        vo.setStatusDistribution(statusDistribution);

        // 近 7 日趋势：含今日，升序，缺失补 0
        Map<String, TrendRow> trendMap = new HashMap<>();
        for (TrendRow row : statsMapper.orderTrend(trendStart, tomorrowStart)) {
            trendMap.put(row.getDt(), row);
        }
        List<DashboardVO.OrderTrend> trend = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate date = today.minusDays(6L - i);
            String key = TimeUtil.formatDate(date);
            TrendRow row = trendMap.get(key);
            DashboardVO.OrderTrend item = new DashboardVO.OrderTrend();
            item.setDate(key);
            item.setOrderCount(row == null || row.getOrderCount() == null ? 0L : row.getOrderCount());
            item.setCompletedCount(row == null || row.getCompletedCount() == null ? 0L : row.getCompletedCount());
            trend.add(item);
        }
        vo.setOrderTrend(trend);

        // 机队汇总（全部无人机）
        FleetSummaryRow fleet = statsMapper.fleetSummary();
        DashboardVO.FleetSummary fleetSummary = new DashboardVO.FleetSummary();
        if (fleet != null) {
            fleetSummary.setTotalDrones(fleet.getTotalDrones() == null ? 0L : fleet.getTotalDrones());
            fleetSummary.setStandbyCount(fleet.getStandbyCount() == null ? 0L : fleet.getStandbyCount());
            fleetSummary.setAverageBattery(fleet.getAverageBattery() == null ? new BigDecimal("0.0")
                    : fleet.getAverageBattery().setScale(1, RoundingMode.HALF_UP));
            fleetSummary.setLowBatteryCount(fleet.getLowBatteryCount() == null ? 0L : fleet.getLowBatteryCount());
        }
        vo.setFleetSummary(fleetSummary);

        // 机队状态分布：固定 6 项（缺省 0）
        Map<String, Long> droneCounts = new HashMap<>();
        for (StatusCountRow row : statsMapper.countDronesByStatus()) {
            if (row.getStatus() != null) {
                droneCounts.put(row.getStatus(), row.getCnt() == null ? 0L : row.getCnt());
            }
        }
        List<DashboardVO.StatusCount> fleetDist = new ArrayList<>();
        for (DroneStatus status : DroneStatus.values()) {
            DashboardVO.StatusCount item = new DashboardVO.StatusCount();
            item.setStatus(status.name());
            item.setLabel(status.getLabel());
            item.setCount(droneCounts.getOrDefault(status.name(), 0L));
            fleetDist.add(item);
        }
        vo.setFleetStatusDistribution(fleetDist);

        // 商家 Top5（仅有效订单）
        List<DashboardVO.TopMerchant> topMerchants = new ArrayList<>();
        for (TopMerchantRow row : statsMapper.topMerchants()) {
            DashboardVO.TopMerchant item = new DashboardVO.TopMerchant();
            item.setMerchantId(row.getMerchantId());
            item.setShopName(row.getShopName());
            item.setOrderCount(row.getOrderCount() == null ? 0L : row.getOrderCount());
            item.setAmount(NumUtil.money(row.getAmount()));
            topMerchants.add(item);
        }
        vo.setTopMerchants(topMerchants);

        // 菜品 Top5（仅有效订单明细）
        List<DashboardVO.TopDish> topDishes = new ArrayList<>();
        for (TopDishRow row : statsMapper.topDishes()) {
            DashboardVO.TopDish item = new DashboardVO.TopDish();
            item.setDishId(row.getDishId());
            item.setDishName(row.getDishName());
            item.setQuantity(row.getQuantity() == null ? 0L : row.getQuantity());
            item.setAmount(NumUtil.money(row.getAmount()));
            topDishes.add(item);
        }
        vo.setTopDishes(topDishes);

        vo.setGeneratedAt(now);
        return vo;
    }
}
