package com.winggo.service;

import com.winggo.entity.DeliveryTask;
import com.winggo.entity.DroneNest;
import com.winggo.entity.OrderEntity;
import com.winggo.vo.TrackingVO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/** Simulation clock. The teaching map uses coordinate units, not GPS metres. */
@Component
public class FlightPlan {
    static final BigDecimal LOW_BATTERY = BigDecimal.valueOf(30);
    final int speed;
    final boolean automatic;
    final int chargeSeconds;

    public FlightPlan(@Value("${WINGGO_FLIGHT_SPEED:10}") int speed,
                      @Value("${WINGGO_AUTO_FLIGHT:true}") boolean automatic,
                      @Value("${WINGGO_CHARGE_SECONDS:60}") int chargeSeconds) {
        this.speed = Math.max(1, Math.min(speed, 100));
        this.automatic = automatic;
        this.chargeSeconds = Math.max(5, chargeSeconds);
    }

    static boolean expired(LocalDateTime ready, LocalDateTime now) {
        return ready == null || !ready.toLocalDate().equals(now.toLocalDate())
                || !ready.plusMinutes(30).isAfter(now);
    }

    private int seconds(double distance) {
        return Math.max(1, (int) Math.ceil(distance / speed));
    }

    int duration(String phase, OrderEntity order, DroneNest nest) {
        return switch (phase) {
            case "LOADING" -> 8 + seconds(RouteBuilder.rawDistance(nest.getX(), nest.getY(), order.getPickupX(), order.getPickupY()));
            case "DELIVERING" -> seconds(RouteBuilder.rawDistance(order.getPickupX(), order.getPickupY(), order.getReceiverX(), order.getReceiverY()));
            case "LANDING" -> 5;
            case "RETURNING" -> seconds(RouteBuilder.rawDistance(order.getReceiverX(), order.getReceiverY(), nest.getX(), nest.getY()));
            case "CHARGING" -> chargeSeconds;
            default -> throw new IllegalArgumentException("未知配送阶段");
        };
    }

    void estimate(TrackingVO result, DeliveryTask task, OrderEntity order, DroneNest nest, LocalDateTime now) {
        result.setStandardSpeed(speed);
        result.setAutomaticFlight(automatic);
        int later = switch (task.getStatus()) {
            case "LOADING" -> duration("DELIVERING", order, nest) + duration("LANDING", order, nest);
            case "DELIVERING" -> duration("LANDING", order, nest);
            case "LANDING" -> 0;
            default -> -1;
        };
        if (later < 0 || task.getUpdatedAt() == null) return;
        var arrival = task.getUpdatedAt().plusSeconds(duration(task.getStatus(), order, nest) + later);
        long left = Duration.between(now, arrival).getSeconds();
        if (left <= 0) return;
        result.setEstimatedArrivalAt(arrival);
        result.setEstimatedMinutesRemaining((int) ((left + 59) / 60));
    }
}
