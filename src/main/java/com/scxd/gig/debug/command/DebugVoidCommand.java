package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 调试单作废命令。
 * 仅非终态可作废；作废后原内容与历轮记录全部保留，单列统计。
 *
 * @param requestId       客户端请求标识
 * @param orderNo         调试单号
 * @param businessVersion 当前业务版本
 * @param reason          作废原因，必填
 */
@Schema(description = "调试单作废")
public record DebugVoidCommand(
        @Schema(description = "客户端请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "调试单号")
        @NotBlank(message = "调试单号不能为空")
        String orderNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion,

        @Schema(description = "作废原因")
        @NotBlank(message = "作废原因不能为空")
        @Size(max = 1000, message = "作废原因长度不能超过 1000")
        String reason
) {
}
