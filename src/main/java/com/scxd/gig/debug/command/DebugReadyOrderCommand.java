package com.scxd.gig.debug.command;

import com.scxd.gig.debug.enums.AssignType;

/**
 * 四项必备条件确认完成后的新单派发命令。
 *
 * @param otherItemsReady 主任是否额外确认了其他物品
 */
public record DebugReadyOrderCommand(String requestId, Long machineId, Long productId, Long processId,
                                     String programDescription, String expectedAt, String remark,
                                     String preparationDescription, boolean otherItemsReady,
                                     AssignType assignType, Long assigneeId) {
}
