package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 本车间待检池条目。
 * 按本轮送检时间分组。主任只读本车间领取进度，检验员看未领取和本人领取的任务。
 */
@Schema(description = "待检池条目")
public record InspectionPoolDTO(
        @Schema(description = "调试单号")
        String orderNo,
        @Schema(description = "待检轮次")
        Integer roundNo,
        @Schema(description = "当前轮实际送检时的派发批次")
        Integer dispatchNo,
        @Schema(description = "产品型号快照")
        String productModel,
        @Schema(description = "工序名称快照")
        String processName,
        @Schema(description = "机台号快照")
        String machineCode,
        @Schema(description = "机台名称快照")
        String machineName,
        @Schema(description = "当前调试员身份快照")
        String assigneeSnapshot,
        @Schema(description = "工单状态")
        String orderStatus,
        @Schema(description = "送检时间")
        LocalDateTime submittedAt,
        @Schema(description = "领取人标识")
        Long claimedBy,
        @Schema(description = "领取人身份快照")
        String claimedSnapshot,
        @Schema(description = "领取时间")
        LocalDateTime claimedAt,
        @Schema(description = "领取状态：UNCLAIMED 未领取 / MINE 本人已领取 / OTHER 他人已领取")
        String claimState,
        @Schema(description = "主单首次派单日期，仅作追溯。待检池按 submittedAt 所在日期分组")
        LocalDate dispatchDate
) {

    public static InspectionPoolDTO of(DebugRound round, DebugOrder order, Long operatorId) {
        String claimState;
        if (null == round.getClaimedBy()) {
            claimState = "UNCLAIMED";
        } else if (round.getClaimedBy().equals(operatorId)) {
            claimState = "MINE";
        } else {
            claimState = "OTHER";
        }
        return new InspectionPoolDTO(
                round.getOrderNo(),
                round.getRoundNo(),
                // 待检池仅含主单当前待检轮。该状态不能重派，主单批次即送检批次，兼容旧轮的建轮批次。
                order.getCurrentDispatchNo(),
                order.getProductModel(),
                order.getProcessName(),
                order.getMachineCode(),
                order.getMachineName(),
                order.getAssigneeSnapshot(),
                order.getStatus().name(),
                round.getSubmittedAt(),
                round.getClaimedBy(),
                round.getClaimedSnapshot(),
                round.getClaimedAt(),
                claimState,
                order.getFirstDispatchedAt() == null ? null : order.getFirstDispatchedAt().toLocalDate()
        );
    }
}
