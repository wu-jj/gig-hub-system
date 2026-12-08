package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugDispatch;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 派发批次响应。旧批次保留，接单信息只记录首次接单。
 */
@Schema(description = "派发批次")
public record DebugDispatchDTO(
        @Schema(description = "派发批次")
        Integer dispatchNo,
        @Schema(description = "分配方式：DESIGNATED/RANDOM")
        String assignType,
        @Schema(description = "被派调试员标识")
        Long assigneeId,
        @Schema(description = "被派调试员身份快照")
        String assigneeSnapshot,
        @Schema(description = "候选范围依据")
        String candidateSnapshot,
        @Schema(description = "派发人标识")
        Long dispatchedBy,
        @Schema(description = "派发人身份快照")
        String dispatchedSnapshot,
        @Schema(description = "派发时间")
        LocalDateTime dispatchedAt,
        @Schema(description = "本批次接单人标识")
        Long acceptedBy,
        @Schema(description = "本批次接单时间")
        LocalDateTime acceptedAt,
        @Schema(description = "操作流水")
        String operationNo
) {

    public static DebugDispatchDTO of(DebugDispatch dispatch) {
        return new DebugDispatchDTO(
                dispatch.getDispatchNo(),
                dispatch.getAssignType().name(),
                dispatch.getAssigneeId(),
                dispatch.getAssigneeSnapshot(),
                dispatch.getCandidateSnapshot(),
                dispatch.getDispatchedBy(),
                dispatch.getDispatchedSnapshot(),
                dispatch.getDispatchedAt(),
                dispatch.getAcceptedBy(),
                dispatch.getAcceptedAt(),
                dispatch.getOperationNo()
        );
    }
}
