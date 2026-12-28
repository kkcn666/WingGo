package com.winggo.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.winggo.common.NumUtil;
import com.winggo.common.enums.DroneStatus;
import com.winggo.common.enums.NestStatus;
import com.winggo.config.WinggoProperties;
import com.winggo.entity.Drone;
import com.winggo.entity.DroneNest;
import com.winggo.entity.OrderEntity;
import com.winggo.mapper.DroneMapper;
import com.winggo.mapper.DroneNestMapper;
import com.winggo.vo.CandidateListVO;
import com.winggo.vo.CandidateVO;
import com.winggo.vo.DispatchThresholdVO;

import lombok.RequiredArgsConstructor;

/**
 * 派单候选计算器：对全部无人机逐机判定硬条件并按契约排序（只读 MySQL，不读缓存）。
 *
 * <p>硬条件：无人机 STANDBY、机巢 ENABLED、电量 ≥ 所需电量、当前载重 + 订单重量 ≤ 最大载重。
 * 排序：eligible 优先，按 distanceToPickup 升序、batteryPercent 降序、id 升序赋 rank=1..n；
 * 非 eligible 按 id 升序排在其后，rank=null。</p>
 */
@Component
@RequiredArgsConstructor
public class CandidateCalculator {

    private final DroneMapper droneMapper;
    private final DroneNestMapper droneNestMapper;
    private final WinggoProperties properties;

    /**
     * 构造派单阈值 VO。
     *
     * @return 阈值
     */
    public DispatchThresholdVO thresholds() {
        WinggoProperties.Dispatch d = properties.getDispatch();
        return new DispatchThresholdVO(d.getEnergyPer100Units(), d.getTakeoffEnergyPercent(),
                d.getLandingEnergyPercent(), d.getSafetyMarginPercent(), d.getChargingTargetPercent());
    }

    /**
     * 计算某订单的全部候选无人机判定。
     *
     * @param order 订单（需包含取餐点/收货点坐标与总重量）
     * @return 候选列表 VO（含阈值与逐机原因）
     */
    public CandidateListVO compute(OrderEntity order) {
        WinggoProperties.Dispatch cfg = properties.getDispatch();
        List<Drone> drones = droneMapper.selectList(new LambdaQueryWrapper<Drone>().orderByAsc(Drone::getId));
        List<DroneNest> nests = droneNestMapper.selectList(null);
        Map<Long, DroneNest> nestMap = new LinkedHashMap<>();
        for (DroneNest nest : nests) {
            nestMap.put(nest.getId(), nest);
        }

        double rawNP = 0.0;
        double rawPD = RouteBuilder.rawDistance(order.getPickupX(), order.getPickupY(),
                order.getReceiverX(), order.getReceiverY());
        int orderWeight = order.getTotalWeightGrams() == null ? 0 : order.getTotalWeightGrams();

        List<CandidateVO> eligible = new ArrayList<>();
        List<CandidateVO> ineligible = new ArrayList<>();
        for (Drone drone : drones) {
            DroneNest nest = nestMap.get(drone.getNestId());
            if (nest == null) {
                // 外键保证机巢存在；若数据异常则跳过该机（不影响其它候选）
                continue;
            }
            rawNP = RouteBuilder.rawDistance(nest.getX(), nest.getY(), order.getPickupX(), order.getPickupY());
            double rawDN = RouteBuilder.rawDistance(order.getReceiverX(), order.getReceiverY(),
                    nest.getX(), nest.getY());
            double rawOutbound = rawNP + rawPD;

            CandidateVO c = new CandidateVO();
            c.setDroneId(drone.getId());
            c.setDroneCode(drone.getCode());
            c.setModel(drone.getModel());
            c.setNestId(nest.getId());
            c.setNestName(nest.getName());
            c.setNestStatus(nest.getStatus());
            c.setStatus(drone.getStatus());
            c.setStatusLabel(DroneStatus.labelOf(drone.getStatus()));
            c.setBatteryPercent(NumUtil.round(drone.getBatteryPercent(), 2));
            c.setMaxPayloadGrams(drone.getMaxPayloadGrams());
            c.setCurrentLoadGrams(drone.getCurrentLoadGrams());
            c.setRemainingPayloadGrams(drone.getMaxPayloadGrams() - drone.getCurrentLoadGrams());
            c.setOrderWeightGrams(orderWeight);
            c.setDistanceToPickup(NumUtil.round(rawNP, 2));
            c.setOutboundDistance(NumUtil.round(rawOutbound, 2));
            c.setReturnDistance(NumUtil.round(rawDN, 2));

            BigDecimal outEnergy = EnergyMath.outboundEnergy(cfg.getTakeoffEnergyPercent(),
                    cfg.getEnergyPer100Units(), cfg.getLandingEnergyPercent(), rawOutbound);
            BigDecimal retEnergy = EnergyMath.returnEnergy(cfg.getEnergyPer100Units(), rawDN);
            BigDecimal required = EnergyMath.requiredEnergy(outEnergy, retEnergy, cfg.getSafetyMarginPercent()).max(FlightPlan.LOW_BATTERY);
            c.setEstimatedOutboundEnergy(outEnergy);
            c.setEstimatedReturnEnergy(retEnergy);
            c.setRequiredEnergy(required);

            boolean statusReady = DroneStatus.STANDBY.name().equals(drone.getStatus());
            boolean nestAvailable = NestStatus.ENABLED.name().equals(nest.getStatus());
            boolean energyEnough = NumUtil.nz(drone.getBatteryPercent()).compareTo(required) >= 0;
            boolean payloadEnough = drone.getCurrentLoadGrams() + orderWeight <= drone.getMaxPayloadGrams();
            c.setStatusReady(statusReady);
            c.setNestAvailable(nestAvailable);
            c.setEnergyEnough(energyEnough);
            c.setPayloadEnough(payloadEnough);

            List<String> reasons = new ArrayList<>();
            if (!statusReady) {
                reasons.add("状态非待命（" + drone.getStatus() + "）");
            }
            if (!nestAvailable) {
                reasons.add("机巢已停用");
            }
            if (!energyEnough) {
                reasons.add(String.format("电量不足：需 %.2f%%，当前 %.2f%%", required, NumUtil.nz(drone.getBatteryPercent())));
            }
            if (!payloadEnough) {
                reasons.add(String.format("载重不足：当前载重 %dg + 订单 %dg > 最大载重 %dg",
                        drone.getCurrentLoadGrams(), orderWeight, drone.getMaxPayloadGrams()));
            }
            c.setReasons(reasons);
            c.setEligible(reasons.isEmpty());
            c.setRank(null);
            if (c.getEligible()) {
                eligible.add(c);
            } else {
                ineligible.add(c);
            }
        }

        // eligible：distanceToPickup↑ → batteryPercent↓ → id↑
        eligible.sort(Comparator
                .comparing(CandidateVO::getDistanceToPickup, Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder()))
                .thenComparing(CandidateVO::getBatteryPercent, Comparator.nullsLast(Comparator.<BigDecimal>reverseOrder()))
                .thenComparing(CandidateVO::getDroneId, Comparator.nullsLast(Comparator.<Long>naturalOrder())));
        for (int i = 0; i < eligible.size(); i++) {
            eligible.get(i).setRank(i + 1);
        }
        // 非 eligible：id 升序排在其后
        ineligible.sort(Comparator.comparing(CandidateVO::getDroneId, Comparator.nullsLast(Comparator.<Long>naturalOrder())));

        List<CandidateVO> all = new ArrayList<>(drones.size());
        all.addAll(eligible);
        all.addAll(ineligible);

        CandidateListVO result = new CandidateListVO();
        result.setOrderId(order.getId());
        result.setOrderNo(order.getOrderNo());
        result.setOrderWeightGrams(orderWeight);
        result.setPickupX(NumUtil.round(order.getPickupX(), 2));
        result.setPickupY(NumUtil.round(order.getPickupY(), 2));
        result.setReceiverX(NumUtil.round(order.getReceiverX(), 2));
        result.setReceiverY(NumUtil.round(order.getReceiverY(), 2));
        result.setEligibleCount(eligible.size());
        result.setCandidates(all);
        result.setThresholds(thresholds());
        return result;
    }
}
