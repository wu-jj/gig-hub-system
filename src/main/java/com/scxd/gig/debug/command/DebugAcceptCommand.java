package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 调试员接单命令。
 * 本人只能接受当前派发批次；重派后旧批次的接单请求按冲突拒绝。
 *
 * @param requestId       客户端请求标识
 * @param orderNo         调试单号
 * @param dispatchNo      派发批次，必须为当前有效批次
 * @param businessVersion 当前业务版本
 */
@Schema(description = "调试员接单")
public record DebugAcceptCommand(
        @Schema(description = "客户端请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "调试单号")
        @NotBlank(message = "调试单号不能为空")
        String orderNo,

        @Schema(description = "派发批次")
        @NotNull(message = "派发批次不能为空")
        Integer dispatchNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion
) {
}
