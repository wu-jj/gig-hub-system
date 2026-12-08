package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 追加判错纠错轮命令。
 * 旧结论保留，不直接改回未检；按纠错类型追加执行轮或检验轮。
 * 纠错权责最终范围见需求待确认项 Q-07，当前实现为车间主任或原判定检验员。
 *
 * @param requestId       客户端请求标识
 * @param orderNo         调试单号
 * @param businessVersion 当前业务版本
 * @param relatedRoundNo  被纠错的原轮次，必须已有判定结论
 * @param correctionType  纠错类型：EXECUTE 追加执行轮 / INSPECT 追加检验轮
 * @param reason          纠错原因，必填
 */
@Schema(description = "追加判错纠错轮")
public record DebugCorrectionCommand(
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

        @Schema(description = "被纠错的原轮次")
        @NotNull(message = "被纠错的原轮次不能为空")
        Integer relatedRoundNo,

        @Schema(description = "纠错类型：EXECUTE/INSPECT")
        @NotBlank(message = "纠错类型不能为空")
        String correctionType,

        @Schema(description = "纠错原因")
        @NotBlank(message = "纠错原因不能为空")
        @Size(max = 1000, message = "纠错原因长度不能超过 1000")
        String reason
) {
}
