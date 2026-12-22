package com.winggo.vo;

import java.time.LocalDateTime;

import lombok.Data;

/**
 * 健康检查 VO：Redis 不可用时 HTTP 仍为 200 且 status=UP（redis 字段为 DOWN）。
 */
@Data
public class HealthVO {

    /** 服务名，固定 winggo-server。 */
    private String service = "winggo-server";

    /** 服务状态，固定 UP。 */
    private String status = "UP";

    /** 当前时间（Asia/Shanghai）。 */
    private LocalDateTime time;

    /** 数据库状态：UP / DOWN。 */
    private String database;

    /** Redis 状态：UP / DOWN。 */
    private String redis;
}
