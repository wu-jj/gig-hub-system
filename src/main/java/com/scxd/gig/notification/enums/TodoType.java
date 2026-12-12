package com.scxd.gig.notification.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 待办类型。
 * 与 biz_todo.type 取值一一对应；待办只描述「谁需要处理什么」，业务办结由业务动作驱动。
 */
public enum TodoType {

    /**
     * 主任派前准备待办
     */
    DEBUG_PREP,

    /**
     * 调试员接单待办
     */
    DEBUG_ACCEPT,

    /**
     * 主任处理现场准备不足反馈
     */
    DEBUG_FEEDBACK_HANDLE,

    /**
     * 检验员待检领取
     */
    DEBUG_INSPECT_CLAIM,

    /**
     * 检验员待判定
     */
    DEBUG_INSPECT_JUDGE,

    /**
     * 维修员接单待办
     */
    REPAIR_ACCEPT,

    /**
     * 主任维修确认待办
     */
    REPAIR_CONFIRM,

    /** 维修异常待核实。 */
    REPAIR_COORDINATE,
    /** 交接待处理。 */
    REPAIR_HANDOVER,
    /** 现场协助待处理。 */
    REPAIR_ASSIST,
    /** 下级超时，待上级接管。 */
    REPAIR_ESCALATE,
    /** 跨车间增援待审批。 */
    REPAIR_HELPER_APPROVAL,

    /**
     * 采购审批待办
     */
    PURCHASE_APPROVAL,

    /**
     * 采购领用待办
     */
    PURCHASE_RECEIVE;

    public static TodoType of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        for (TodoType type : values()) {
            if (type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new ServiceException(String.format("未知的待办类型【%s】", value));
    }
}
