package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 调试员现场准备不足反馈命令。
 * 反馈成功后原单回到待准备，当前派发批次停止继续送检，此前凭证全部保留。
 *
 * @param requestId       客户端请求标识
 * @param orderNo         调试单号
 * @param dispatchNo      当前派发批次
 * @param roundNo         当前调试轮次
 * @param businessVersion 当前业务版本
 * @param items           条件不足项：清扫、机台、刀具、夹具、其他
 * @param description     现场具体说明，其他项需写明具体物品或条件
 */
@Schema(description = "调试员现场准备不足反馈")
public record DebugFeedbackCommand(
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

        @Schema(description = "条件不足项")
        @NotEmpty(message = "至少选择一项条件不足项")
        List<String> items,

        @Schema(description = "现场具体说明")
        @NotBlank(message = "现场具体说明不能为空")
        @Size(max = 1000, message = "现场说明长度不能超过 1000")
        String description
) {
}
