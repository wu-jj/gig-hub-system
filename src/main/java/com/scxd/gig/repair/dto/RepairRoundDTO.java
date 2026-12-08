package com.scxd.gig.repair.dto;

import com.scxd.gig.repair.entity.RepairRound;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 维修轮次与主任确认响应。
 * 到岗、完工、请求确认与主任结论分别记录；已完工轮给出有效工时，
 * 进行中轮只给出已历时，不混入已完工平均。
 */
@Schema(description = "维修轮次")
public record RepairRoundDTO(
        @Schema(description = "维修轮次")
        Integer roundNo,
        @Schema(description = "轮次原因：FIRST/REWORK/CORRECTION")
        String reasonType,
        @Schema(description = "本轮首次有效到岗时间")
        LocalDateTime startedAt,
        @Schema(description = "本轮首次有效完工时间")
        LocalDateTime finishedAt,
        @Schema(description = "请求主任到场时间，不等于完工时间")
        LocalDateTime confirmRequestedAt,
        @Schema(description = "主任结论：SUCCESS/REWORK")
        String confirmResult,
        @Schema(description = "返工说明")
        String confirmReason,
        @Schema(description = "确认人标识")
        Long confirmBy,
        @Schema(description = "确认时间")
        LocalDateTime confirmAt,
        @Schema(description = "纠错原因")
        String correctionReason,
        @Schema(description = "被纠错的原轮次")
        Integer relatedRoundNo,
        @Schema(description = "产生本轮的操作流水")
        String operationNo,
        @Schema(description = "本轮有效维修工时（分钟），到岗至完工，包含待料；未完工为空")
        Long repairMinutes,
        @Schema(description = "进行中轮已历时（分钟），未到岗为空")
        Long elapsedMinutes,
        @Schema(description = "本轮是否仍在进行中")
        boolean inProgress
) {

    public static RepairRoundDTO of(RepairRound round, LocalDateTime now) {
        Long repairMinutes = null;
        Long elapsedMinutes = null;
        if (null != round.getStartedAt()) {
            if (null != round.getFinishedAt()) {
                repairMinutes = Duration.between(round.getStartedAt(), round.getFinishedAt()).toMinutes();
            } else {
                elapsedMinutes = Duration.between(round.getStartedAt(), now).toMinutes();
            }
        }
        return new RepairRoundDTO(
                round.getRoundNo(),
                round.getReasonType().name(),
                round.getStartedAt(),
                round.getFinishedAt(),
                round.getConfirmRequestedAt(),
                null == round.getConfirmResult() ? null : round.getConfirmResult().name(),
                round.getConfirmReason(),
                round.getConfirmBy(),
                round.getConfirmAt(),
                round.getCorrectionReason(),
                round.getRelatedRoundNo(),
                round.getOperationNo(),
                repairMinutes,
                elapsedMinutes,
                null == round.getFinishedAt()
        );
    }
}
