package com.scxd.gig.repair.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 待料恢复维修命令。
 * 仍有未领物料时必须说明为何可以继续维修；恢复后追加待料结束事件，维修工时不扣减待料。
 * 未领齐时能否恢复与部分到货领用规则见需求待确认项 Q-08。
 *
 * @param requestId       请求标识
 * @param repairNo        维修单号
 * @param roundNo         当前维修轮次
 * @param businessVersion 当前业务版本
 * @param reason          恢复原因
 */
@Schema(description = "待料恢复维修")
public record RepairResumeCommand(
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

        @Schema(description = "恢复原因")
        @NotBlank(message = "恢复原因不能为空")
        @Size(max = 1000, message = "恢复原因长度不能超过 1000")
        String reason
) {
}
