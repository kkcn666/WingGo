package com.winggo.mapper.row;

import lombok.Data;

/**
 * 按状态分组计数行。
 */
@Data
public class StatusCountRow {

    /** 状态编码。 */
    private String status;

    /** 数量。 */
    private Long cnt;
}
