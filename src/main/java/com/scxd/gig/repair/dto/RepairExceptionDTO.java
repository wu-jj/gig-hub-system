package com.scxd.gig.repair.dto;

import com.scxd.gig.repair.entity.RepairException;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 异常报告和领导处置结论，对应原派工批次。 */
@Schema(description = "维修异常")
public record RepairExceptionDTO(
        @Schema(description = "异常编号") String exceptionNo,
        @Schema(description = "涉及的派工批次") Long assignmentId,
        @Schema(description = "异常类别") String exceptionType,
        @Schema(description = "报告人，系统触发为空") Long reportedBy,
        @Schema(description = "报告时间") LocalDateTime reportedAt,
        @Schema(description = "待办责任领导") Long handlerId,
        @Schema(description = "现场核实原因") String verifiedReason,
        @Schema(description = "处置动作") String resolutionType,
        @Schema(description = "处置说明") String resolutionNote,
        @Schema(description = "处置人") Long resolvedBy,
        @Schema(description = "处置时间") LocalDateTime resolvedAt,
        @Schema(description = "处理状态") String status,
        @Schema(description = "当前登录人是否可以审批本次协作") boolean canApprove,
        @Schema(description = "当前登录人是否可以核实协作人拒接或未回应") boolean canResolve
) {
    public static RepairExceptionDTO of(RepairException item, boolean canApprove, boolean canResolve) {
        return new RepairExceptionDTO(item.getExceptionNo(), item.getAssignmentId(), item.getExceptionType(),
                item.getReportedBy(), item.getReportedAt(), item.getHandlerId(), item.getVerifiedReason(),
                item.getResolutionType(), item.getResolutionNote(), item.getResolvedBy(), item.getResolvedAt(),
                item.getStatus(), canApprove, canResolve);
    }
}
