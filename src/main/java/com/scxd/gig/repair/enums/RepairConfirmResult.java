package com.scxd.gig.repair.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 主任确认结论。
 * 与 repair_round.confirm_result 取值一一对应；同一轮提交后固化，只产生一次有效结论。
 */
public enum RepairConfirmResult {

    /**
     * 维修成功：设备正常运行，结单
     */
    SUCCESS,

    /**
     * 返工：不能正常运行，原因必填，保留本轮并追加新轮
     */
    REWORK;

    public static RepairConfirmResult of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("确认结论不能为空");
        }
        String normalized = value.trim();
        for (RepairConfirmResult result : values()) {
            if (result.name().equalsIgnoreCase(normalized)) {
                return result;
            }
        }
        throw new ServiceException(String.format("未知的确认结论【%s】", value));
    }
}
