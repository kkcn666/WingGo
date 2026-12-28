package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/**
 * 订单配送追踪 VO（E-04，双端共用；始终读库，不返回缓存陈迹）。
 */
@Data
public class TrackingVO {

    /** 模拟说明（固定文案）。 */
    public static final String SIMULATION_NOTICE = "飞行轨迹、位置、电量与预计送达时间均为教学模拟数据，不代表真实飞行。";

    /** 订单 id。 */
    private Long orderId;

    /** 订单号。 */
    private String orderNo;

    /** 订单状态。 */
    private String orderStatus;

    /** 订单状态中文标签。 */
    private String orderStatusLabel;

    /** 当前阶段：优先取任务状态，无任务/待派时取订单状态。 */
    private String phase;

    /** 阶段中文标签。 */
    private String phaseLabel;

    /** 订单时间线。 */
    private List<TimelineItemVO> timeline = new ArrayList<>();

    /** 关联无人机（当前/最近任务关联无人机的最新档案；无任务为 null）。 */
    private TrackingDrone drone;

    /** 当前/最近任务（无任务为 null）。 */
    private TrackingTask task;

    /** 完整计划路线（16 点；无任务为 []）。 */
    private List<RoutePoint> route = new ArrayList<>();

    /** 已走轨迹（trace_point 按 seq 升序、去重并重新编号）。 */
    private List<TraveledPoint> traveled = new ArrayList<>();

    /** 当前位置（traveled 最后一点；无轨迹为 null）。 */
    private Position currentPosition;

    /** 进度百分比（0–100，整数）。 */
    private int progressPercent;

    /** 预计剩余分钟（模拟；终态/无任务为 null）。 */
    private Integer estimatedMinutesRemaining;
    private int standardSpeed;
    private boolean automaticFlight;

    /** 预计到达时间（模拟；仅活跃任务阶段有值）。 */
    private LocalDateTime estimatedArrivalAt;

    /** 管理员可用的合法推进事件（无活跃任务为 []）。 */
    private List<String> allowedEvents = new ArrayList<>();

    /** 模拟说明。 */
    private String simulationNotice = SIMULATION_NOTICE;

    /**
     * 追踪无人机信息。
     */
    @Data
    public static class TrackingDrone {

        /** 无人机 id。 */
        private Long id;

        /** 编号。 */
        private String code;

        /** 型号。 */
        private String model;

        /** 当前状态。 */
        private String status;

        /** 状态中文标签。 */
        private String statusLabel;

        /** 当前电量。 */
        private BigDecimal batteryPercent;

        /** 所属机巢 id。 */
        private Long nestId;

        /** 所属机巢名称。 */
        private String nestName;

        /** 当前载重（g）。 */
        private Integer currentLoadGrams;

        /** 最大载重（g）。 */
        private Integer maxPayloadGrams;

        /** 当前活跃任务 id（若已释放则为 null）。 */
        private Long currentTaskId;

        /** 当前活跃任务对应订单号（若已释放则为 null）。 */
        private String currentOrderNo;
    }

    /**
     * 追踪任务信息。
     */
    @Data
    public static class TrackingTask {

        /** 任务 id。 */
        private Long id;

        /** 任务号。 */
        private String taskNo;

        /** 任务状态。 */
        private String status;

        /** 状态中文标签。 */
        private String statusLabel;

        /** 无人机 id。 */
        private Long droneId;

        /** 无人机编号。 */
        private String droneCode;

        /** 起飞机巢 id。 */
        private Long nestId;

        /** 起飞机巢名称。 */
        private String nestName;

        /** 创建/派单时间。 */
        private LocalDateTime createdAt;

        /** 起飞时间。 */
        private LocalDateTime startedAt;

        /** 送达时间。 */
        private LocalDateTime deliveredAt;

        /** 返航到达/开始充电时间。 */
        private LocalDateTime returnedAt;

        /** 充电完成/任务结束时间。 */
        private LocalDateTime completedAt;
    }

    /**
     * 计划路线点。
     */
    @Data
    public static class RoutePoint {

        /** 归一化 x。 */
        private BigDecimal x;

        /** 归一化 y。 */
        private BigDecimal y;

        /** 点类型：NEST / WAYPOINT / PICKUP / DELIVERY。 */
        private String kind;
    }

    /**
     * 已走轨迹点。
     */
    @Data
    public static class TraveledPoint {

        /** 重排后的顺序号（从 1 开始）。 */
        private Integer seq;

        /** 归一化 x。 */
        private BigDecimal x;

        /** 归一化 y。 */
        private BigDecimal y;

        /** 点类型。 */
        private String kind;

        /** 记录时间。 */
        private LocalDateTime recordedAt;
    }

    /**
     * 当前位置（归一化坐标）。
     */
    @Data
    public static class Position {

        /** 归一化 x。 */
        private BigDecimal x;

        /** 归一化 y。 */
        private BigDecimal y;
    }
}
