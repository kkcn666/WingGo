package com.winggo.vo;

import java.math.BigDecimal;

import lombok.Data;

/**
 * 订单详情内嵌的无人机简要信息。
 */
@Data
public class OrderDroneVO {

    /** 无人机 id。 */
    private Long id;

    /** 无人机编号。 */
    private String code;

    /** 型号。 */
    private String model;

    /** 当前运行状态。 */
    private String status;

    /** 状态中文标签。 */
    private String statusLabel;

    /** 当前电量。 */
    private BigDecimal batteryPercent;

    /** 所属机巢 id。 */
    private Long nestId;

    /** 所属机巢名称。 */
    private String nestName;
}
