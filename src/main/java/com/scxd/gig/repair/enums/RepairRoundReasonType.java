package com.scxd.gig.repair.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 维修轮次产生原因。
 * 与 repair_round.reason_type 取值一一对应；返工与纠错分别统计，准备反馈不混入维修返工。
 */
public enum RepairRoundReasonType {

    /**
     * 首轮：报修派工产生
     */
    FIRST,

    /**
     * 返工：主任确认不能运行后退回产生
     */
    REWORK,

    /**
     * 纠错：误确认后追加，原结论保留
     */
    CORRECTION;

    public static RepairRoundReasonType of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("轮次原因不能为空");
        }
        String normalized = value.trim();
        for (RepairRoundReasonType type : values()) {
            if (type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new ServiceException(String.format("未知的轮次原因【%s】", value));
    }
}
