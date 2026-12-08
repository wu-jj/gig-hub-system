package com.scxd.gig.repair.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 主任维修确认命令。
 * 成功结单；返工必须填写原因，保留本轮并追加新轮给原维修员。
 *
 * @param requestId       请求标识
 * @param repairNo        维修单号
 * @param roundNo         当前维修轮次
 * @param businessVersion 当前业务版本
 * @param result          确认结论 SUCCESS/REWORK
 * @param reason          返工原因，返工必填
 */
@Schema(description = "主任维修确认")
public record RepairConfirmCommand(
        @Schema(description = "请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "维修单号")
        @NotBlank(message = "维修单号不能为空")
        String repairNo,

        @Schema(description = "当前维修轮次")
        @NotNull(message = "维修轮次不能为空")
        Integer roundNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion,

        @Schema(description = "确认结论：SUCCESS/REWORK")
        @NotBlank(message = "确认结论不能为空")
        String result,

        @Schema(description = "返工原因，返工必填")
        @Size(max = 1000, message = "返工原因长度不能超过 1000")
        String reason
) {
}
