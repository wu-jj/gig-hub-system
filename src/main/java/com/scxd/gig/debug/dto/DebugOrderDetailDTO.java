package com.scxd.gig.debug.dto;

import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.audit.dto.AuditDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 调试单详情响应。
 * 汇总主单、历次准备确认、派发批次、现场反馈、调试轮次与检验结论、
 * 已确认附件以及完整事件时间线；历史记录全部保留，不做覆盖。
 */
@Schema(description = "调试单详情")
public record DebugOrderDetailDTO(
        @Schema(description = "调试单主单")
        DebugOrderDTO order,
        @Schema(description = "历次准备确认，按确认时间升序")
        List<DebugPrepRecordDTO> prepRecords,
        @Schema(description = "历次派发批次，按批次升序")
        List<DebugDispatchDTO> dispatches,
        @Schema(description = "现场准备不足反馈，按反馈时间升序")
        List<DebugFeedbackDTO> feedbacks,
        @Schema(description = "调试轮次与检验结论，按轮次升序")
        List<DebugRoundDTO> rounds,
        @Schema(description = "本单已确认附件，按上传时间升序")
        List<AttachmentDTO> attachments,
        @Schema(description = "完整事件时间线，按业务生效时间升序")
        List<AuditDTO> events
) {
}
