package com.winggo.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 机巢与无人机管理请求 DTO。
 */
public final class FleetDtos {

    private FleetDtos() {
    }

    /**
     * 机巢新增/修改请求（修改时字段可部分缺省）。
     */
    @Data
    public static class NestRequest {

        /** 机巢编号（1–30 字符，唯一）。 */
        private String code;

        /** 机巢名称（1–50 字符，唯一）。 */
        private String name;

        /** 所在位置说明（1–100 字符）。 */
        private String locationName;

        /** 归一化坐标 x（0–1000）。 */
        private BigDecimal x;

        /** 归一化坐标 y（0–1000）。 */
        private BigDecimal y;

        /** 容量（1–20）。 */
        private Integer capacity;

        /** 状态：ENABLED / DISABLED（可选）。 */
        private String status;

        /** 备注（≤255）。 */
        private String remark;
    }

    /**
     * 机巢启停请求（H-05）。
     */
    @Data
    public static class NestStatusRequest {

        /** 目标状态：ENABLED / DISABLED。 */
        @NotBlank(message = "status 不能为空")
        private String status;
    }

    /**
     * 无人机新增请求（H-09）。
     */
    @Data
    public static class DroneCreateRequest {

        /** 无人机编号（1–30 字符，唯一）。 */
        private String code;

        /** 型号（1–50 字符）。 */
        private String model;

        /** 所属机巢 id。 */
        private Long nestId;

        /** 最大载重（g，>0 且 ≤50000）。 */
        private Integer maxPayloadGrams;

        /** 额定续航（分钟，可选，默认 30）。 */
        private Integer ratedEnduranceMinutes;

        /** 额定耗电参数（可选，默认 2.50；仅档案展示）。 */
        private BigDecimal energyPer100Units;

        /** 初始电量（0–100，必填）。 */
        private BigDecimal initialBatteryPercent;

        /** 备注（≤255）。 */
        private String remark;
    }

    /**
     * 无人机档案修改请求（H-10）：不接收运行态字段（status/battery/currentLoad/currentTask）。
     */
    @Data
    public static class DroneUpdateRequest {

        /** 型号。 */
        private String model;

        /** 所属机巢 id（运行中不可变更）。 */
        private Long nestId;

        /** 最大载重（g）。 */
        private Integer maxPayloadGrams;

        /** 额定续航（分钟）。 */
        private Integer ratedEnduranceMinutes;

        /** 额定耗电参数（档案展示）。 */
        private BigDecimal energyPer100Units;

        /** 备注。 */
        private String remark;
    }
}
