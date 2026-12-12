package com.scxd.gig.audit.dto;

import com.scxd.gig.audit.entity.BizEvent;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 审计事件响应。
 */
@Schema(description = "业务事件流水")
public record AuditDTO(
        @Schema(description = "操作流水 OP-NNNNNN")
        String operationNo,
        @Schema(description = "业务域")
        String businessType,
        @Schema(description = "业务单号")
        String businessNo,
        @Schema(description = "动作标识")
        String action,
        @Schema(description = "动作前状态")
        String previousState,
        @Schema(description = "动作后状态")
        String nextState,
        @Schema(description = "关联原记录")
        String targetRecord,
        @Schema(description = "原因说明")
        String reason,
        @Schema(description = "补充明细")
        String detail,
        @Schema(description = "操作人账号标识")
        Long operatorId,
        @Schema(description = "操作时身份快照")
        String operatorSnapshot,
        @Schema(description = "业务生效时间")
        LocalDateTime occurredAt,
        @Schema(description = "服务器接收时间")
        LocalDateTime receivedAt,
        @Schema(description = "客户端请求标识")
        String requestId,
        @Schema(description = "动作产生的新单号或新轮次")
        String newBizNo,
        @Schema(description = "代记所对应的实际工作人员")
        Long onBehalfOfId,
        @Schema(description = "操作来源，系统任务记为 SYSTEM")
        String actionSource
) {

    public static AuditDTO of(BizEvent event) {
        return new AuditDTO(
                event.getOperationNo(),
                event.getBusinessType() == null ? null : event.getBusinessType().name(),
                event.getBusinessNo(),
                event.getAction(),
                event.getPreviousState(),
                event.getNextState(),
                event.getTargetRecord(),
                event.getReason(),
                event.getDetail(),
                event.getOperatorId(),
                event.getOperatorSnapshot(),
                event.getOccurredAt(),
                event.getReceivedAt(),
                event.getRequestId(),
                event.getNewBizNo(),
                event.getOnBehalfOfId(),
                event.getActionSource()
        );
    }
}
