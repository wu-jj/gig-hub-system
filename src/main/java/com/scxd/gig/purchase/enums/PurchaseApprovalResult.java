package com.scxd.gig.purchase.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 采购审批决定。
 * 同一版本只产生一次有效决定，任一审批人首个有效决定即生效，另一人只可查看结果。
 */
public enum PurchaseApprovalResult {

    /**
     * 批准：进入已批准，等待维修主管登记采购
     */
    APPROVED,

    /**
     * 驳回：原因必填，等待原申请维修员按同采购组重提新版本
     */
    REJECTED;

    public static PurchaseApprovalResult of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("审批决定不能为空");
        }
        String normalized = value.trim();
        for (PurchaseApprovalResult result : values()) {
            if (result.name().equalsIgnoreCase(normalized)) {
                return result;
            }
        }
        throw new ServiceException(String.format("未知的审批决定【%s】", value));
    }
}
