package com.scxd.gig.purchase.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 采购版本单状态。
 * 与 purchase_order.status 取值一一对应。
 *
 * <p>每个版本独立演进：驳回后原版本保持已驳回，重提生成同采购组的新版本，
 * 旧版本不覆盖、不删除，也不重复充当一笔新的有效采购。</p>
 */
public enum PurchaseOrderStatus {

    /**
     * 待审批：申请已提交，等待同车间主任或维修主管任一人决定
     */
    PENDING_APPROVAL,

    /**
     * 已批准：首个有效决定为批准
     */
    APPROVED,

    /**
     * 已驳回：首个有效决定为驳回，原因必填；驳回本身不代表维修已恢复
     */
    REJECTED,

    /**
     * 采购中：维修主管已登记采购
     */
    PROCURING,

    /**
     * 已到货：到货凭证已固化，通知当前领用责任人
     */
    ARRIVED,

    /**
     * 已领用：当前领用责任人本人确认领用，联动待料结束与维修恢复
     */
    RECEIVED;

    /**
     * 终态：不再接受任何采购动作。
     */
    public boolean isTerminal() {
        return REJECTED == this || RECEIVED == this;
    }

    /**
     * 是否为未处置采购，即仍占用物料与待料区间的状态。
     * 维修单作废时存在未处置采购的处置规则见需求待确认项 Q-09。
     */
    public boolean isOpen() {
        return !isTerminal();
    }

    public static PurchaseOrderStatus of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        for (PurchaseOrderStatus status : values()) {
            if (status.name().equalsIgnoreCase(normalized)) {
                return status;
            }
        }
        throw new ServiceException(String.format("未知的采购状态【%s】", value));
    }
}
