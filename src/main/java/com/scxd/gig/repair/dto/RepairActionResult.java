package com.scxd.gig.repair.dto;

import com.scxd.gig.idempotency.IdempotentResult;
import com.scxd.gig.repair.entity.RepairOrder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 维修线写动作结果。
 * 实现幂等结果接口：同一请求标识重试时直接返回首次成功结果快照，
 * 不重复产生维修单、轮次、结论或通知。
 *
 * @param repairNo        维修单号
 * @param status          动作后状态
 * @param currentRoundNo  动作后当前维修轮次
 * @param reworkCount     动作后返工次数
 * @param correctionCount 动作后纠错次数
 * @param assigneeId      动作后被派维修员
 * @param businessVersion 动作后业务版本
 * @param operationNo     本次动作的操作流水
 * @param occurredAt      业务生效时间
 */
@Schema(description = "维修线写动作结果")
public record RepairActionResult(
        @Schema(description = "维修单号")
        String repairNo,
        @Schema(description = "动作后状态")
        String status,
        @Schema(description = "动作后当前维修轮次")
        Integer currentRoundNo,
        @Schema(description = "动作后返工次数")
        Integer reworkCount,
        @Schema(description = "动作后纠错次数")
        Integer correctionCount,
        @Schema(description = "动作后被派维修员标识")
        Long assigneeId,
        @Schema(description = "动作后业务版本")
        Integer businessVersion,
        @Schema(description = "本次动作的操作流水")
        String operationNo,
        @Schema(description = "业务生效时间")
        LocalDateTime occurredAt
) implements IdempotentResult {

    @Override
    public String businessNo() {
        return repairNo;
    }

    public static RepairActionResult of(RepairOrder order, String operationNo, LocalDateTime occurredAt) {
        return new RepairActionResult(
                order.getRepairNo(),
                order.getStatus().name(),
                order.getCurrentRoundNo(),
                order.getReworkCount(),
                order.getCorrectionCount(),
                order.getAssigneeId(),
                order.getBusinessVersion(),
                operationNo,
                occurredAt
        );
    }
}
