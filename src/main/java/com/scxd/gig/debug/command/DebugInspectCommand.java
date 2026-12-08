package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 提交检验判定命令。
 * 合格可直接提交，不要求检验照片；不合格至少一条完整尺寸明细。
 * 判定后结论固化，同轮只产生一次有效结论。
 *
 * @param requestId       客户端请求标识
 * @param orderNo         调试单号
 * @param roundNo         当前轮次
 * @param businessVersion 当前业务版本
 * @param result          判定结果：QUALIFIED 合格 / UNQUALIFIED 不合格
 * @param defects         不合格尺寸明细，不合格时至少一条且每行三字段完整
 * @param remark          检验说明，选填
 */
@Schema(description = "提交检验判定")
public record DebugInspectCommand(
        @Schema(description = "客户端请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "调试单号")
        @NotBlank(message = "调试单号不能为空")
        String orderNo,

        @Schema(description = "当前轮次")
        @NotNull(message = "调试轮次不能为空")
        Integer roundNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion,

        @Schema(description = "判定结果：QUALIFIED/UNQUALIFIED")
        @NotBlank(message = "判定结果不能为空")
        String result,

        @Schema(description = "不合格尺寸明细")
        @Valid
        List<DebugDefectCommand> defects,

        @Schema(description = "检验说明")
        @Size(max = 1000, message = "检验说明长度不能超过 1000")
        String remark
) {
}
