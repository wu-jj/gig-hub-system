package com.scxd.gig.repair.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 维修接单命令。
 * 只记录接受时间，到岗时间仍为空；返工轮由原维修员继续，无需重新接单。
 *
 * @param requestId       请求标识
 * @param repairNo        维修单号
 * @param businessVersion 当前业务版本，用于识别过期操作
 */
@Schema(description = "维修接单")
public record RepairAcceptCommand(
        @Schema(description = "请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "维修单号")
        @NotBlank(message = "维修单号不能为空")
        String repairNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion
) {
}
