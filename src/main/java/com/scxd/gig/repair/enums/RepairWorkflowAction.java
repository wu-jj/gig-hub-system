package com.scxd.gig.repair.enums;

import com.scxd.gig.exception.ServiceException;

/** 通用办理接口的动作白名单。原接单、报工、验收与作废仍走各自的专用命令。 */
public enum RepairWorkflowAction {

    /** 现场本人动作。 */
    DECLINE, START, ASSIST, HANDOVER, ACCEPT_HELPER,

    /** 主任核实、协调与改派。 */
    REASSIGN, ADD_HELPER, PROXY_START, RESUME,

    /** 协作人可以结束自己的协作，领导需指定被结束的协作人并填写原因。 */
    END_HELPER,

    /** 结束未响应的协作邀请或核实协作人拒接，保留原员工回执。 */
    RESOLVE_HELPER,

    /** 增援方逐笔审批。 */
    APPROVE_HELPER, REJECT_HELPER,

    /** 上级接管或纠正误验收。 */
    TAKE_OVER, CORRECT;

    public static RepairWorkflowAction of(String action) {
        for (RepairWorkflowAction candidate : values()) {
            if (candidate.name().equals(action)) {
                return candidate;
            }
        }
        throw new ServiceException("不支持该维修办理动作");
    }
}
