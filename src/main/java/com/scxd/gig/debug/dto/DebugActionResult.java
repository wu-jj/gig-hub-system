package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.idempotency.IdempotentResult;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 调试线写动作结果。
 * 实现幂等结果接口：同一请求标识重试时直接返回首次成功结果快照，
 * 不重复产生单据、批次、轮次、结论或通知。
 *
 * @param orderNo            调试单号
 * @param status             动作后状态
 * @param preparationStatus  动作后当前准备结果
 * @param currentDispatchNo  动作后当前派发批次
 * @param currentRoundNo     动作后当前调试轮次
 * @param currentAssigneeId  动作后当前调试员
 * @param reworkCount        检验返工次数
 * @param correctionCount    误判纠错次数
 * @param businessVersion    动作后业务版本
 * @param feedbackNo         本次动作产生的现场反馈编号
 * @param operationNo        本次动作的操作流水
 * @param occurredAt         业务生效时间
 */
@Schema(description = "调试线写动作结果")
public record DebugActionResult(
        @Schema(description = "调试单号")
        String orderNo,
        @Schema(description = "动作后状态")
        String status,
        @Schema(description = "动作后当前准备结果")
        String preparationStatus,
        @Schema(description = "动作后当前派发批次")
        Integer currentDispatchNo,
        @Schema(description = "动作后当前调试轮次")
        Integer currentRoundNo,
        @Schema(description = "动作后当前调试员标识")
        Long currentAssigneeId,
        @Schema(description = "检验返工次数")
        Integer reworkCount,
        @Schema(description = "误判纠错次数")
        Integer correctionCount,
        @Schema(description = "动作后业务版本")
        Integer businessVersion,
        @Schema(description = "本次动作产生的现场反馈编号")
        String feedbackNo,
        @Schema(description = "本次动作的操作流水")
        String operationNo,
        @Schema(description = "业务生效时间")
        LocalDateTime occurredAt
) implements IdempotentResult {

    @Override
    public String businessNo() {
        return orderNo;
    }

    public static DebugActionResult of(DebugOrder order, String operationNo, LocalDateTime occurredAt) {
        return of(order, operationNo, occurredAt, null);
    }

    public static DebugActionResult of(DebugOrder order, String operationNo, LocalDateTime occurredAt, String feedbackNo) {
        return new DebugActionResult(
                order.getOrderNo(),
                order.getStatus().name(),
                order.getPreparationStatus().name(),
                order.getCurrentDispatchNo(),
                order.getCurrentRoundNo(),
                order.getCurrentAssigneeId(),
                order.getReworkCount(),
                order.getCorrectionCount(),
                order.getBusinessVersion(),
                feedbackNo,
                operationNo,
                occurredAt
        );
    }
}
