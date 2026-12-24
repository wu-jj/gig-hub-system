package com.scxd.gig.debug.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 准备确认结果。
 * 与 debug_order.preparation_status、debug_prep_record.result 取值一一对应。
 * 「已完成」表示本次所需清扫、机台、刀具、夹具和物品条件均已齐备。
 */
public enum PreparationStatus {

    /**
     * 未完成：存在缺项，或尚未由主任正式确认
     */
    UNFINISHED,

    /**
     * 已完成：本次所需条件全部就绪
     */
    COMPLETED;

    public static PreparationStatus of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("准备结果不能为空");
        }
        String normalized = value.trim();
        for (PreparationStatus status : values()) {
            if (status.name().equalsIgnoreCase(normalized)) {
                return status;
            }
        }
        throw new ServiceException(String.format("未知的准备结果【%s】", value));
    }
}
