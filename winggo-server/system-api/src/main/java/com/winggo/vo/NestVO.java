package com.winggo.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 机巢 VO（含无人机数量统计）。
 */
@Data
public class NestVO {

    /** 机巢 id。 */
    private Long id;

    /** 机巢编号。 */
    private String code;

    /** 机巢名称。 */
    private String name;

    /** 所在位置说明。 */
    private String locationName;

    /** 归一化 x。 */
    private BigDecimal x;

    /** 归一化 y。 */
    private BigDecimal y;

    /** 容量。 */
    private Integer capacity;

    /** 状态：ENABLED / DISABLED。 */
    private String status;

    /** 状态中文标签。 */
    private String statusLabel;

    /** 备注。 */
    private String remark;

    /** 该机巢全部无人机数量。 */
    private Integer droneCount;

    /** 可用（STANDBY）无人机数量；机巢停用时为 0。 */
    private Integer availableDroneCount;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 更新时间。 */
    private LocalDateTime updatedAt;
}
