package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 领取检验命令。
 * 领取时再次核对状态、车间、轮次和领取人，首个成功者占有当前轮判定权；
 * 同人重复领取返回原领取记录，多人并发仅一人成功。
 *
 * @param requestId       客户端请求标识
 * @param orderNo         调试单号
 * @param roundNo         待检轮次
 * @param businessVersion 当前业务版本
 */
@Schema(description = "领取检验")
public record DebugClaimCommand(
        @Schema(description = "客户端请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "调试单号")
        @NotBlank(message = "调试单号不能为空")
        String orderNo,

        @Schema(description = "待检轮次")
        @NotNull(message = "调试轮次不能为空")
        Integer roundNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion
) {
}
