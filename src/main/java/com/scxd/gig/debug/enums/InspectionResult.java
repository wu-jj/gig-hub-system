package com.scxd.gig.debug.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 检验判定结果。
 * 与 debug_round.inspection_result 取值一一对应；结论提交后固化，同轮只产生一次有效结论。
 */
public enum InspectionResult {

    /**
     * 合格
     */
    QUALIFIED,

    /**
     * 不合格：至少一条完整尺寸明细
     */
    UNQUALIFIED;

    public static InspectionResult of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("检验结论不能为空");
        }
        String normalized = value.trim();
        for (InspectionResult result : values()) {
            if (result.name().equalsIgnoreCase(normalized)) {
                return result;
            }
        }
        throw new ServiceException(String.format("未知的检验结论【%s】", value));
    }
}
