package com.winggo.common.enums;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import lombok.Getter;

/**
 * 订单列表的状态分组筛选。
 *
 * <p>ACTIVE = WAIT_ACCEPT/ACCEPTED/READY/ASSIGNED/DELIVERING/DELIVERED；
 * COMPLETED = COMPLETED；CLOSED = CANCELLED/EXCEPTION；
 * DISPATCH_ACTIVE（仅管理端）= ASSIGNED/DELIVERING/DELIVERED。</p>
 */
@Getter
public enum OrderStatusGroup {

    ACTIVE("进行中", Arrays.asList("WAIT_ACCEPT", "ACCEPTED", "READY", "ASSIGNED", "DELIVERING", "DELIVERED")),
    COMPLETED("已完成", Collections.singletonList("COMPLETED")),
    CLOSED("已关闭", Arrays.asList("CANCELLED", "EXCEPTION")),
    DISPATCH_ACTIVE("配送执行中", Arrays.asList("ASSIGNED", "DELIVERING", "DELIVERED"));

    /** 中文说明。 */
    private final String label;

    /** 包含的订单状态编码列表。 */
    private final List<String> statuses;

    OrderStatusGroup(String label, List<String> statuses) {
        this.label = label;
        this.statuses = statuses;
    }

    /**
     * 解析分组编码。
     *
     * @param code                分组编码
     * @param allowDispatchActive 是否允许 DISPATCH_ACTIVE（仅管理端）
     * @return 枚举或 null
     */
    public static OrderStatusGroup parse(String code, boolean allowDispatchActive) {
        if (code == null) {
            return null;
        }
        for (OrderStatusGroup value : values()) {
            if (value.name().equals(code)) {
                if (value == DISPATCH_ACTIVE && !allowDispatchActive) {
                    return null;
                }
                return value;
            }
        }
        return null;
    }
}
