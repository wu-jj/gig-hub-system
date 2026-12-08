package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugOrder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 调试单列表与主单响应。
 * 日期分组口径：已派发按首次派单日期，未派待准备按创建日期并明确标注。
 */
@Schema(description = "调试单")
public record DebugOrderDTO(
        @Schema(description = "调试单号 WO-yyyyMMdd-NNN")
        String orderNo,
        @Schema(description = "工单状态")
        String status,
        @Schema(description = "当前准备结果")
        String preparationStatus,
        @Schema(description = "工厂标识")
        Long factoryId,
        @Schema(description = "车间标识")
        Long workshopId,
        @Schema(description = "产线标识")
        Long lineId,
        @Schema(description = "机台标识")
        Long machineId,
        @Schema(description = "机台号快照")
        String machineCode,
        @Schema(description = "机台名称快照")
        String machineName,
        @Schema(description = "产品标识")
        Long productId,
        @Schema(description = "产品型号快照")
        String productModel,
        @Schema(description = "工序标识")
        Long processId,
        @Schema(description = "工序名称快照")
        String processName,
        @Schema(description = "程序调试说明")
        String programDescription,
        @Schema(description = "当前调试员标识")
        Long currentAssigneeId,
        @Schema(description = "当前调试员身份快照")
        String assigneeSnapshot,
        @Schema(description = "当前派发批次")
        Integer currentDispatchNo,
        @Schema(description = "当前调试轮次")
        Integer currentRoundNo,
        @Schema(description = "检验返工次数")
        Integer reworkCount,
        @Schema(description = "误判纠错次数")
        Integer correctionCount,
        @Schema(description = "首次派单时间，重派不覆盖")
        LocalDateTime firstDispatchedAt,
        @Schema(description = "最近派单时间")
        LocalDateTime latestDispatchedAt,
        @Schema(description = "期望完成时间")
        LocalDateTime expectedAt,
        @Schema(description = "派单备注")
        String remark,
        @Schema(description = "合格完成时间")
        LocalDateTime completedAt,
        @Schema(description = "作废原因")
        String voidReason,
        @Schema(description = "作废时间")
        LocalDateTime voidAt,
        @Schema(description = "当前业务版本")
        Integer businessVersion,
        @Schema(description = "分组日期")
        LocalDate groupDate,
        @Schema(description = "分组口径：DISPATCH 首次派单日期 / CREATED 创建日期")
        String groupBy,
        @Schema(description = "创建时间")
        LocalDateTime createdTime
) {

    public static DebugOrderDTO of(DebugOrder order) {
        boolean dispatched = null != order.getFirstDispatchedAt();
        return new DebugOrderDTO(
                order.getOrderNo(),
                order.getStatus().name(),
                order.getPreparationStatus().name(),
                order.getFactoryId(),
                order.getWorkshopId(),
                order.getLineId(),
                order.getMachineId(),
                order.getMachineCode(),
                order.getMachineName(),
                order.getProductId(),
                order.getProductModel(),
                order.getProcessId(),
                order.getProcessName(),
                order.getProgramDescription(),
                order.getCurrentAssigneeId(),
                order.getAssigneeSnapshot(),
                order.getCurrentDispatchNo(),
                order.getCurrentRoundNo(),
                order.getReworkCount(),
                order.getCorrectionCount(),
                order.getFirstDispatchedAt(),
                order.getLatestDispatchedAt(),
                order.getExpectedAt(),
                order.getRemark(),
                order.getCompletedAt(),
                order.getVoidReason(),
                order.getVoidAt(),
                order.getBusinessVersion(),
                dispatched ? order.getFirstDispatchedAt().toLocalDate() : order.getCreatedTime().toLocalDate(),
                dispatched ? "DISPATCH" : "CREATED",
                order.getCreatedTime()
        );
    }
}
