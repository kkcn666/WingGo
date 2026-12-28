package com.winggo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import com.winggo.config.WinggoProperties;
import com.winggo.entity.Drone;
import com.winggo.entity.DroneNest;
import com.winggo.entity.OrderEntity;
import com.winggo.mapper.DroneMapper;
import com.winggo.mapper.DroneNestMapper;
import com.winggo.service.CandidateCalculator;
import com.winggo.vo.CandidateVO;

/** M-05 / FR-03. Mapper fixtures keep the dispatch policy test independent of MySQL and Redis. */
class CandidateCalculatorUnitTest {
    private final DroneMapper drones = mock(DroneMapper.class);
    private final DroneNestMapper nests = mock(DroneNestMapper.class);
    private final CandidateCalculator calculator = new CandidateCalculator(drones, nests, new WinggoProperties());

    private Drone drone(long id, String battery) {
        Drone d = new Drone();
        d.setId(id);
        d.setNestId(1L);
        d.setStatus("STANDBY");
        d.setMaxPayloadGrams(1000);
        d.setCurrentLoadGrams(100);
        d.setBatteryPercent(new BigDecimal(battery));
        return d;
    }

    private List<CandidateVO> calculate(String status, int weight, Drone... fleet) {
        DroneNest nest = new DroneNest();
        nest.setId(1L);
        nest.setStatus(status);
        nest.setX(BigDecimal.ZERO);
        nest.setY(BigDecimal.ZERO);
        when(nests.selectList(null)).thenReturn(List.of(nest));
        when(drones.selectList(any())).thenReturn(List.of(fleet));
        OrderEntity order = new OrderEntity();
        order.setPickupX(BigDecimal.ZERO);
        order.setPickupY(BigDecimal.ZERO);
        order.setReceiverX(BigDecimal.valueOf(100));
        order.setReceiverY(BigDecimal.ZERO);
        order.setTotalWeightGrams(weight);
        return calculator.compute(order).getCandidates();
    }

    @Test
    void acceptsExactBatteryAndPayloadLimits() {
        // Short flight needs 16.5%, but idle drones below 30% must recharge first.
        assertThat(calculate("ENABLED", 900, drone(1, "16.5")).get(0).getEligible()).isFalse();
        assertThat(calculate("ENABLED", 900, drone(1, "29.99")).get(0).getEligible()).isFalse();
        CandidateVO c = calculate("ENABLED", 900, drone(1, "30")).get(0);
        assertThat(c.getRequiredEnergy()).isEqualByComparingTo("30");
        assertThat(c.getEligible()).isTrue();
        assertThat(c.getRank()).isEqualTo(1);
    }

    @Test
    void preservesAllFourReasonsWithoutAssigningRank() {
        Drone d = drone(1, "16.4");
        d.setStatus("CHARGING");
        CandidateVO c = calculate("DISABLED", 901, d).get(0);
        assertThat(c.getEligible()).isFalse();
        assertThat(c.getReasons()).hasSize(4);
        assertThat(c.getRank()).isNull();
    }

    @Test
    void equalDistanceUsesHigherBatteryThenLowerId() {
        var rows = calculate("ENABLED", 900, drone(3, "50"), drone(2, "60"), drone(1, "60"));
        assertThat(rows).extracting(CandidateVO::getDroneId).containsExactly(1L, 2L, 3L);
        assertThat(rows).extracting(CandidateVO::getRank).containsExactly(1, 2, 3);
    }
}
