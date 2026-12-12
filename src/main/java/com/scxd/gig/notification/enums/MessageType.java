package com.scxd.gig.notification.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 站内消息类型。
 * 与 biz_message.type 取值一一对应，命名长度不超过 40 字符。
 */
public enum MessageType {

    /**
     * 调试派单：首次发布或原单重新派发成功，接收人为当前被派调试员
     */
    DEBUG_DISPATCH,

    /**
     * 调试不合格：检验不合格结论提交成功，接收人为原调试员
     */
    DEBUG_UNQUALIFIED,

    /**
     * 调试完工待检：送检成功，接收人为本车间启用检验员
     */
    DEBUG_WAIT_INSPECT,

    /**
     * 现场准备不足：调试员提交现场反馈，接收人为本车间主任
     */
    DEBUG_PREP_SHORTAGE,

    /**
     * 调试结果抄送：合格结果抄送主任与调试员，抄送范围见 Q-10
     */
    DEBUG_RESULT_COPY,

    /**
     * 维修派工：报修发布成功，接收人为被派维修员
     */
    REPAIR_DISPATCH,

    /**
     * 维修请求到场：维修员提交完工确认请求，接收人为本车间主任
     */
    REPAIR_CONFIRM_REQUEST,

    /**
     * 维修成功或返工：主任结论提交成功，接收人为原维修员
     */
    REPAIR_CONFIRM_RESULT,

    /** 主任核实接单异常、现场问题。 */
    REPAIR_COORDINATE,
    /** 下班前交接提示、交接办理。 */
    REPAIR_HANDOVER,
    /** 现场协助申请与增援。 */
    REPAIR_ASSIST,
    /** 逾期办理，通知上一级有权处理的负责人。 */
    REPAIR_ESCALATE,
    /** 跨车间支援审批。 */
    REPAIR_HELPER_APPROVAL,
    /** 接班前、接班后的本人回执提醒。 */
    REPAIR_RECEIPT_REMINDER,

    /**
     * 采购申请：新申请或驳回后新版本提交成功，接收人为本车间主任与维修主管
     */
    PURCHASE_APPLY,

    /**
     * 采购审批结果：任一审批决定成功，接收人为申请维修员与另一审批岗位
     */
    PURCHASE_APPROVAL_RESULT,

    /**
     * 采购到货：到货照与到货确认成功，接收人为原维修员
     */
    PURCHASE_ARRIVED,

    /**
     * 作废或纠错：有权操作者提交成功，接收人为当前任务相关办理人
     */
    VOID_OR_CORRECTION;

    public static MessageType of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        for (MessageType type : values()) {
            if (type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new ServiceException(String.format("未知的消息类型【%s】", value));
    }
}
