package com.winggo.mapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.winggo.mapper.row.FleetSummaryRow;
import com.winggo.mapper.row.StatusCountRow;
import com.winggo.mapper.row.TopDishRow;
import com.winggo.mapper.row.TopMerchantRow;
import com.winggo.mapper.row.TrendRow;

/**
 * 数据看板聚合查询 Mapper（全部为真实数据库聚合，日期边界按上海时区由调用方传入）。
 */
@Mapper
public interface StatsMapper {

    /**
     * 按订单状态分组计数。
     *
     * @return 状态计数行（仅包含有数据的订单状态）
     */
    @Select("SELECT status AS status, COUNT(*) AS cnt FROM orders GROUP BY status")
    List<StatusCountRow> countOrdersByStatus();

    /**
     * 按无人机状态分组计数。
     *
     * @return 状态计数行（仅包含有数据的无人机状态）
     */
    @Select("SELECT status AS status, COUNT(*) AS cnt FROM drone GROUP BY status")
    List<StatusCountRow> countDronesByStatus();

    /**
     * 订单总数。
     *
     * @return 总数
     */
    @Select("SELECT COUNT(*) FROM orders")
    long countOrders();

    /**
     * 统计时间段内新建订单数。
     *
     * @param start 起始时间（含）
     * @param end   结束时间（不含）
     * @return 数量
     */
    @Select("SELECT COUNT(*) FROM orders WHERE created_at >= #{start} AND created_at < #{end}")
    long countOrdersBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /**
     * 统计时间段内有效订单（排除 CANCELLED/EXCEPTION）的模拟交易额。
     *
     * @param start 起始时间（含）
     * @param end   结束时间（不含）
     * @return 金额合计（无数据返回 0）
     */
    @Select("SELECT COALESCE(SUM(total_amount), 0) FROM orders WHERE created_at >= #{start} AND created_at < #{end} "
            + "AND status NOT IN ('CANCELLED', 'EXCEPTION')")
    BigDecimal sumValidTurnoverBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /**
     * 已送达/已完成订单的平均配送秒数（delivering_at → delivered_at）。
     *
     * @return 平均秒数；无样本返回 null
     */
    @Select("SELECT AVG(TIMESTAMPDIFF(SECOND, delivering_at, delivered_at)) FROM orders "
            + "WHERE status IN ('COMPLETED', 'DELIVERED') AND delivering_at IS NOT NULL AND delivered_at IS NOT NULL")
    Double averageDeliverySeconds();

    /**
     * 近 N 日按 created_at 上海自然日聚合的订单趋势（orderCount 为当日新单数，completedCount 为其中当前 COMPLETED 的数量）。
     *
     * @param start 起始时间（含，当日 00:00:00）
     * @param end   结束时间（不含，次日 00:00:00）
     * @return 按日期升序的聚合行
     */
    @Select("SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS dt, COUNT(*) AS order_count, "
            + "COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed_count "
            + "FROM orders WHERE created_at >= #{start} AND created_at < #{end} "
            + "GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d') ORDER BY dt ASC")
    List<TrendRow> orderTrend(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /**
     * 有效订单数 Top5 商家（排除 CANCELLED/EXCEPTION）。
     *
     * @return 商家聚合行
     */
    @Select("SELECT o.merchant_id AS merchant_id, m.shop_name AS shop_name, COUNT(*) AS order_count, "
            + "COALESCE(SUM(o.total_amount), 0) AS amount "
            + "FROM orders o JOIN merchant m ON m.id = o.merchant_id "
            + "WHERE o.status NOT IN ('CANCELLED', 'EXCEPTION') "
            + "GROUP BY o.merchant_id, m.shop_name "
            + "ORDER BY order_count DESC, amount DESC, o.merchant_id ASC LIMIT 5")
    List<TopMerchantRow> topMerchants();

    /**
     * 有效订单明细销量 Top5 菜品（排除 CANCELLED/EXCEPTION）。
     *
     * @return 菜品聚合行
     */
    @Select("SELECT oi.dish_id AS dish_id, MAX(oi.dish_name) AS dish_name, SUM(oi.quantity) AS quantity, "
            + "COALESCE(SUM(oi.subtotal), 0) AS amount "
            + "FROM order_item oi JOIN orders o ON o.id = oi.order_id "
            + "WHERE o.status NOT IN ('CANCELLED', 'EXCEPTION') "
            + "GROUP BY oi.dish_id ORDER BY quantity DESC, amount DESC, oi.dish_id ASC LIMIT 5")
    List<TopDishRow> topDishes();

    /**
     * 机队汇总（按全部无人机统计，含停用机巢中的无人机）。
     *
     * @return 汇总行
     */
    @Select("SELECT COUNT(*) AS total_drones, "
            + "COALESCE(SUM(CASE WHEN status = 'STANDBY' THEN 1 ELSE 0 END), 0) AS standby_count, "
            + "COALESCE(AVG(battery_percent), 0) AS average_battery, "
            + "COALESCE(SUM(CASE WHEN battery_percent < 30 THEN 1 ELSE 0 END), 0) AS low_battery_count "
            + "FROM drone")
    FleetSummaryRow fleetSummary();
}
