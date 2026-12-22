package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 数据看板聚合 VO（ADMIN；真实数据库聚合 + Redis 30 秒短缓存）。
 */
@Data
public class DashboardVO {

    /** 核心指标卡。 */
    private Overview overview = new Overview();

    /** 订单状态分布（固定 9 项，缺省 0）。 */
    private List<StatusCount> statusDistribution = new ArrayList<>();

    /** 近 7 日订单趋势（含今日，升序，缺失补 0）。 */
    private List<OrderTrend> orderTrend = new ArrayList<>();

    /** 机队汇总（全部无人机）。 */
    private FleetSummary fleetSummary = new FleetSummary();

    /** 机队状态分布（固定 6 项，缺省 0）。 */
    private List<StatusCount> fleetStatusDistribution = new ArrayList<>();

    /** 有效订单数 Top5 商家。 */
    private List<TopMerchant> topMerchants = new ArrayList<>();

    /** 有效销量 Top5 菜品。 */
    private List<TopDish> topDishes = new ArrayList<>();

    /** 生成时间。 */
    private LocalDateTime generatedAt;

    /**
     * 核心指标卡。
     */
    @Data
    public static class Overview {

        /** 订单总数。 */
        private Long totalOrders = 0L;

        /** 今日新建订单数。 */
        private Long todayOrders = 0L;

        /** 已完成订单数。 */
        private Long completedOrders = 0L;

        /** 已取消订单数。 */
        private Long cancelledOrders = 0L;

        /** 异常订单数。 */
        private Long exceptionOrders = 0L;

        /** 完成率 %（1 位小数）。 */
        private BigDecimal completionRate = BigDecimal.ZERO;

        /** 今日模拟交易额（有效订单，2 位小数）。 */
        private BigDecimal todaySimulatedTurnover = BigDecimal.ZERO;

        /** 平均配送时长（分钟，1 位小数）。 */
        private BigDecimal averageDeliveryMinutes = BigDecimal.ZERO;
    }

    /**
     * 状态计数项。
     */
    @Data
    public static class StatusCount {

        /** 状态编码。 */
        private String status;

        /** 状态中文标签。 */
        private String label;

        /** 数量。 */
        private Long count;
    }

    /**
     * 近 7 日趋势项。
     */
    @Data
    public static class OrderTrend {

        /** 日期 yyyy-MM-dd。 */
        private String date;

        /** 当日新建订单数。 */
        private Long orderCount = 0L;

        /** 当日新建订单中当前状态为 COMPLETED 的数量。 */
        private Long completedCount = 0L;
    }

    /**
     * 机队汇总（全部无人机）。
     */
    @Data
    public static class FleetSummary {

        /** 无人机总数。 */
        private Long totalDrones = 0L;

        /** 待命数量（含停用机巢中的无人机）。 */
        private Long standbyCount = 0L;

        /** 平均电量（1 位小数）。 */
        private BigDecimal averageBattery = BigDecimal.ZERO;

        /** 低电量（<30%）数量。 */
        private Long lowBatteryCount = 0L;
    }

    /**
     * 商家订单 Top 项（仅有效订单）。
     */
    @Data
    public static class TopMerchant {

        /** 商家 id。 */
        private Long merchantId;

        /** 店铺名称。 */
        private String shopName;

        /** 有效订单数。 */
        private Long orderCount;

        /** 有效订单金额合计。 */
        private BigDecimal amount;
    }

    /**
     * 菜品销量 Top 项（仅有效订单明细）。
     */
    @Data
    public static class TopDish {

        /** 菜品 id。 */
        private Long dishId;

        /** 菜品名称。 */
        private String dishName;

        /** 销量（数量合计）。 */
        private Long quantity;

        /** 金额合计。 */
        private BigDecimal amount;
    }
}
