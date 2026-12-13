package com.scxd.gig.debug.command;

import com.scxd.gig.debug.enums.AssignType;

/** 各项准备已逐项确认完成后的内部新单派发命令。 */
public record DebugReadyOrderCommand(String requestId, Long machineId, Long productId, Long processId,
                                     String programDescription, String expectedAt, String remark,
                                     String preparationDescription, AssignType assignType, Long assigneeId) {
}
