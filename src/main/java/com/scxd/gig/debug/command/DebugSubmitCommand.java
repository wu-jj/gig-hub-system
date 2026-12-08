package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 提交调试结果送检命令。
 * 首轮送检必须同时具备本批次工位照与本轮产品照；返工轮必须新增本轮产品照。
 * 同轮重复送检不重复创建待检项或通知。
 *
 * @param requestId       客户端请求标识
 * @param orderNo         调试单号
 * @param dispatchNo      当前派发批次
 * @param roundNo         当前调试轮次
 * @param businessVersion 当前业务版本
 * @param description     调试或返工说明，选填
 */
@Schema(description = "提交调试结果送检")
public record DebugSubmitCommand(
        @Schema(description = "客户端请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "调试单号")
        @NotBlank(message = "调试单号不能为空")
        String orderNo,

        @Schema(description = "当前派发批次")
        @NotNull(message = "派发批次不能为空")
        Integer dispatchNo,

        @Schema(description = "当前调试轮次")
        @NotNull(message = "调试轮次不能为空")
        Integer roundNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion,

        @Schema(description = "调试或返工说明")
        @Size(max = 1000, message = "调试说明长度不能超过 1000")
        String description
) {
}
