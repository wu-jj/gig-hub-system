package com.scxd.gig.repair.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 维修单状态。
 * 与 repair_order.status 取值一一对应。
 *
 * <p>状态与「是否已到岗」「是否已拍完工照」分别保存：
 * 不得根据「维修中」推断到岗时间，也不得把完工照上传等同于主任确认成功。</p>
 */
public enum RepairOrderStatus {

    /**
     * 待接单：已报修派工，等待被派维修员接单
     */
    WAIT_ACCEPT,

    /** 本人已收到并承接，等待到岗拍照开工。 */
    ACCEPTED,

    /** 无法承接、超时未响应或申请协助，等待领导核实。 */
    WAIT_COORDINATION,

    /** 已释放原主修，等待重新安排。 */
    WAIT_HANDOVER,

    /**
     * 维修中：已明确开工
     */
    REPAIRING,

    /**
     * 采购中：已发起采购申请，维修暂停等待物料
     */
    PURCHASING,

    /**
     * 待确认：维修员已明确请求主任到场确认
     */
    WAIT_CONFIRM,

    /**
     * 返工中：主任确认不能运行并退回，等待原维修员新一轮到岗
     */
    REWORKING,

    /**
     * 维修成功：主任确认设备正常运行，结单
     */
    SUCCESS,

    /**
     * 已作废：原记录与采购保留，单列统计
     */
    VOIDED;

    /** 本轮尚待主修开工，普通接单与原主修返工沿用同一规则。 */
    public boolean awaitingStart() {
        return this == ACCEPTED || this == REWORKING;
    }

    /**
     * 是否已到终态，终态单据只读。
     */
    public boolean isTerminal() {
        return this == SUCCESS || this == VOIDED;
    }

    public static RepairOrderStatus of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        for (RepairOrderStatus status : values()) {
            if (status.name().equalsIgnoreCase(normalized)) {
                return status;
            }
        }
        throw new ServiceException(String.format("未知的维修单状态【%s】", value));
    }
}
