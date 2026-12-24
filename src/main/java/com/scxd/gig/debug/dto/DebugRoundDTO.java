package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugFeedback;
import com.scxd.gig.debug.entity.DebugRound;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 调试轮次与检验结论响应。
 * 同轮只产生一次有效结论，历轮结果全部保留。
 */
@Schema(description = "调试轮次与检验结论")
public record DebugRoundDTO(
        @Schema(description = "调试轮次")
        Integer roundNo,
        @Schema(description = "本轮实际送检批次，尚未送检时为建轮批次")
        Integer dispatchNo,
        @Schema(description = "轮次原因：FIRST/REWORK/CORRECTION")
        String reasonType,
        @Schema(description = "调试或返工说明")
        String description,
        @Schema(description = "送检人标识")
        Long submittedBy,
        @Schema(description = "送检人身份快照")
        String submittedSnapshot,
        @Schema(description = "送检时间")
        LocalDateTime submittedAt,
        @Schema(description = "领取人标识")
        Long claimedBy,
        @Schema(description = "领取人身份快照")
        String claimedSnapshot,
        @Schema(description = "领取时间")
        LocalDateTime claimedAt,
        @Schema(description = "检验结论：QUALIFIED/UNQUALIFIED")
        String inspectionResult,
        @Schema(description = "检验人标识")
        Long inspectedBy,
        @Schema(description = "检验人身份快照")
        String inspectedSnapshot,
        @Schema(description = "检验时间")
        LocalDateTime inspectedAt,
        @Schema(description = "检验说明")
        String inspectionRemark,
        @Schema(description = "误判纠错原因")
        String correctionReason,
        @Schema(description = "纠错关联原轮")
        Integer relatedRoundNo,
        @Schema(description = "操作流水")
        String operationNo,
        @Schema(description = "不合格尺寸明细，合格为空")
        List<DebugDefectDTO> defects
) {

    public static DebugRoundDTO of(DebugRound round, List<DebugFeedback> feedbacks, List<DebugDefectDTO> defects) {
        return new DebugRoundDTO(
                round.getRoundNo(),
                round.submissionDispatchNo(feedbacks),
                round.getReasonType().name(),
                round.getDescription(),
                round.getSubmittedBy(),
                round.getSubmittedSnapshot(),
                round.getSubmittedAt(),
                round.getClaimedBy(),
                round.getClaimedSnapshot(),
                round.getClaimedAt(),
                null == round.getInspectionResult() ? null : round.getInspectionResult().name(),
                round.getInspectedBy(),
                round.getInspectedSnapshot(),
                round.getInspectedAt(),
                round.getInspectionRemark(),
                round.getCorrectionReason(),
                round.getRelatedRoundNo(),
                round.getOperationNo(),
                defects
        );
    }
}
