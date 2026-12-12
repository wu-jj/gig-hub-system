package com.scxd.gig.app.server.debug.dto;

import com.scxd.gig.debug.command.DebugReadyOrderCommand;
import com.scxd.gig.debug.enums.AssignType;
import com.scxd.gig.exception.ServiceException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** App 主任一次提交的调试任务、五项准备确认和分配方式。 */
@Schema(description = "调试新单确认准备完成并直接派发")
public record AppDebugDispatchRequest(
        @NotBlank(message = "请求标识不能为空") @Size(max = 64, message = "请求标识长度不能超过 64") String requestId,
        @NotNull(message = "调试机台不能为空") @Positive Long machineId,
        @NotNull(message = "调试产品不能为空") @Positive Long productId,
        @NotNull(message = "调试工序不能为空") @Positive Long processId,
        @Size(max = 1000, message = "程序调试说明长度不能超过 1000") String programDescription,
        @Size(max = 64, message = "期望完成时间格式不正确") String expectedAt,
        @Size(max = 1000, message = "备注长度不能超过 1000") String remark,
        @Size(max = 1000, message = "准备说明长度不能超过 1000") String preparationDescription,
        @Schema(description = "机台已清扫", requiredMode = Schema.RequiredMode.REQUIRED) Boolean machineCleaned,
        @Schema(description = "机台已可作业", requiredMode = Schema.RequiredMode.REQUIRED) Boolean machineReady,
        @Schema(description = "刀具已齐备", requiredMode = Schema.RequiredMode.REQUIRED) Boolean toolsReady,
        @Schema(description = "夹具已齐备", requiredMode = Schema.RequiredMode.REQUIRED) Boolean fixturesReady,
        @Schema(description = "其他物品已齐备", requiredMode = Schema.RequiredMode.REQUIRED) Boolean otherItemsReady,
        @NotNull(message = "分配方式不能为空") AssignType assignType,
        @Positive Long assigneeId
) {
    /** 只有五项确认全部为真才可生成已就绪派发命令。 */
    public DebugReadyOrderCommand toReadyOrder() {
        if (!(Boolean.TRUE.equals(machineCleaned) && Boolean.TRUE.equals(machineReady)
                && Boolean.TRUE.equals(toolsReady) && Boolean.TRUE.equals(fixturesReady) && Boolean.TRUE.equals(otherItemsReady))) {
            throw new ServiceException("请确认机台清扫、机台可作业、刀具、夹具和其他物品全部齐备");
        }
        if (assignType == AssignType.RANDOM && assigneeId != null) {
            throw new ServiceException("随机派发无需选择被派调试员");
        }
        return new DebugReadyOrderCommand(requestId, machineId, productId, processId, programDescription, expectedAt,
                remark, preparationDescription, assignType, assigneeId);
    }
}
