package com.scxd.gig.workflow.dto;

import com.scxd.gig.workflow.entity.WorkflowRule;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 流程规则及最近维护信息。可编辑标记按本次请求的身份、客户端和授权范围计算。 */
@Schema(description = "车间维修计时规则")
public record WorkflowRuleDTO(
        @Schema(description = "车间标识") Long workshopId,
        @Schema(description = "上班前提前提醒分钟数") int beforeShiftMinutes,
        @Schema(description = "接单催办分钟数") int receiptReminderMinutes,
        @Schema(description = "未回应上报分钟数") int receiptTimeoutMinutes,
        @Schema(description = "首次待验收超时分钟数") int confirmationTimeoutMinutes,
        @Schema(description = "协调、增援审批及后续逐级上报间隔分钟数") int escalationMinutes,
        @Schema(description = "班末提前交接提醒分钟数") int handoverMinutes,
        @Schema(description = "规则版本，零表示尚未维护") long version,
        @Schema(description = "最近修改人标识") Long updatedBy,
        @Schema(description = "最近修改人称呼") String updatedByName,
        @Schema(description = "最近修改时间") LocalDateTime updatedAt,
        @Schema(description = "当前请求是否有权编辑该车间规则") boolean editable
) {

    public static WorkflowRuleDTO of(WorkflowRule rule, String name, boolean editable) {
        return new WorkflowRuleDTO(rule.getWorkshopId(), rule.getBeforeShiftMinutes(), rule.getReceiptReminderMinutes(),
                rule.getReceiptTimeoutMinutes(), rule.getConfirmationTimeoutMinutes(), rule.getEscalationMinutes(),
                rule.getHandoverMinutes(), rule.getVersion(), rule.getUpdatedBy(), name, rule.getUpdatedAt(), editable);
    }
}
