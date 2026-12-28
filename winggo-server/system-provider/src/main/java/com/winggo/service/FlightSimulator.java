package com.winggo.service;

import com.winggo.common.BusinessException;
import com.winggo.common.TimeUtil;
import com.winggo.entity.DeliveryTask;
import com.winggo.entity.OrderEntity;
import com.winggo.mapper.DeliveryTaskMapper;
import com.winggo.mapper.DroneNestMapper;
import com.winggo.mapper.OrderMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/** Only advances the local teaching state machine. No aircraft control interface. */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
class FlightSimulator {
    private final FlightPlan plan;
    private final DeliveryFlowService flow;
    private final DeliveryTaskMapper tasks;
    private final OrderMapper orders;
    private final DroneNestMapper nests;
    private final CacheService cache;
    private final JdbcTemplate db;
    private static final Map<String,String> EVENTS = Map.of(
            "LOADING","START_DELIVERY", "DELIVERING","BEGIN_LANDING", "LANDING","CONFIRM_DELIVERED",
            "RETURNING","CONFIRM_RETURNED", "CHARGING","COMPLETE_CHARGING");

    @Scheduled(initialDelay = 3000, fixedDelay = 2000)
    void tick() {
        if (!plan.automatic) return;
        var now = TimeUtil.now();
        chargeIdleDrones();
        for (DeliveryTask task : tasks.selectList(new LambdaQueryWrapper<DeliveryTask>()
                .in(DeliveryTask::getStatus, EVENTS.keySet()))) {
            try {
                var order = orders.selectById(task.getOrderId());
                var nest = nests.selectById(task.getNestId());
                if (order == null || nest == null || task.getUpdatedAt() == null) continue;
                var due = task.getUpdatedAt().plusSeconds(plan.duration(task.getStatus(), order, nest));
                if (!now.isBefore(due)) flow.advanceFromTimer(order.getId(), task.getId(), EVENTS.get(task.getStatus()));
            } catch (BusinessException conflict) {
                log.debug("任务状态已变化，下一轮重新核对 taskId={}", task.getId());
            } catch (RuntimeException ex) {
                log.warn("模拟推进失败 taskId={} type={}", task.getId(), ex.getClass().getSimpleName());
            }
        }

        for (OrderEntity order : orders.selectList(new LambdaQueryWrapper<OrderEntity>()
                .eq(OrderEntity::getStatus,"READY").orderByAsc(OrderEntity::getReadyAt, OrderEntity::getId))) {
            try {
                if (FlightPlan.expired(order.getReadyAt(), now)) flow.expireFromTimer(order.getId());
                else if (!now.isBefore(order.getReadyAt().plusSeconds(12))) flow.dispatchFromTimer(order.getId());
            } catch (BusinessException busy) {
                // No eligible drone or a concurrent operator won the conditional update.
                log.debug("等待可用运力 orderId={}", order.getId());
            } catch (RuntimeException ex) {
                log.warn("模拟派单失败 orderId={} type={}", order.getId(), ex.getClass().getSimpleName());
            }
        }
    }

    private void chargeIdleDrones() {
        int start = db.update("""
                UPDATE drone SET status='CHARGING',updated_at=NOW()
                WHERE current_task_id IS NULL AND status='STANDBY' AND battery_percent<?
                """, FlightPlan.LOW_BATTERY);
        int finish = db.update("""
                UPDATE drone SET status='STANDBY',battery_percent=100,updated_at=NOW()
                WHERE current_task_id IS NULL AND status='CHARGING' AND updated_at<=?
                """, TimeUtil.now().minusSeconds(plan.chargeSeconds));
        if (start + finish > 0) cache.evictDashboard();
    }
}
