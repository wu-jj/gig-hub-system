package com.scxd.gig.repair.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 维修紧急程度。
 * 仅用于展示与筛选，不替代派工权限，也不改变状态流转规则。
 */
public enum RepairUrgency {

    /**
     * 一般
     */
    NORMAL,

    /**
     * 紧急
     */
    URGENT;

    public static RepairUrgency of(String value) {
        if (value == null || value.isBlank()) {
            return NORMAL;
        }
        String normalized = value.trim();
        for (RepairUrgency urgency : values()) {
            if (urgency.name().equalsIgnoreCase(normalized)) {
                return urgency;
            }
        }
        throw new ServiceException(String.format("未知的紧急程度【%s】", value));
    }
}
