package com.scxd.gig.debug.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 调试单状态。
 * 与 debug_order.status 取值一一对应；「待检验已领取」是同一主状态下的领取属性，
 * 由 debug_round.claimed_by 表达，不单独占用主状态。
 */
public enum DebugOrderStatus {

    /**
     * 待准备：尚未首次派发，或现场反馈后等待主任补齐条件
     */
    PENDING_PREP,

    /**
     * 待接单：已产生派发批次，等待被派调试员接单
     */
    WAIT_ACCEPT,

    /**
     * 调试中：首轮执行中
     */
    DEBUGGING,

    /**
     * 待检验：已送检，等待本车间检验员领取与判定
     */
    WAIT_INSPECT,

    /**
     * 返工中：检验不合格或误判纠错后进入的新执行轮
     */
    REWORKING,

    /**
     * 合格完成
     */
    QUALIFIED,

    /**
     * 已作废：内容保留，单列统计
     */
    VOIDED;

    /**
     * 是否已到终态，终态单据只读。
     */
    public boolean isTerminal() {
        return this == QUALIFIED || this == VOIDED;
    }

    /** 调试员接单后及返工执行中可追加执行照并主动送检。 */
    public boolean isExecuting() {
        return this == DEBUGGING || this == REWORKING;
    }

    public static DebugOrderStatus of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        for (DebugOrderStatus status : values()) {
            if (status.name().equalsIgnoreCase(normalized)) {
                return status;
            }
        }
        throw new ServiceException(String.format("未知的调试单状态【%s】", value));
    }
}
