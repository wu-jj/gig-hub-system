package com.scxd.gig.debug.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 调试轮次原因。
 * 与 debug_round.reason_type 取值一一对应；准备不足反馈不增加轮次。
 */
public enum RoundReasonType {

    /**
     * 首次执行轮
     */
    FIRST,

    /**
     * 检验不合格导致的返工轮
     */
    REWORK,

    /**
     * 误判纠错轮
     */
    CORRECTION;

    public static RoundReasonType of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("轮次原因不能为空");
        }
        String normalized = value.trim();
        for (RoundReasonType type : values()) {
            if (type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new ServiceException(String.format("未知的轮次原因【%s】", value));
    }
}
