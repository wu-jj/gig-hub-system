package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 确认准备完成并派发命令。
 * 仅适用于尚未首次派发的待准备单；现场反馈后的重派必须使用重派动作。
 *
 * @param requestId              客户端请求标识
 * @param orderNo                调试单号
 * @param businessVersion        当前业务版本，用于识别过期操作
 * @param preparationItems       本次确认的准备项目
 * @param preparationDescription 准备完成说明
 * @param assignType             分配方式：DESIGNATED 指定 / RANDOM 随机
 * @param assigneeId             指定被派人，指定方式必填
 * @param remark                 追加备注，选填
 */
@Schema(description = "确认准备完成并派发")
public record DebugPublishCommand(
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

        @Schema(description = "必选机台清扫、机台可作业、刀具、夹具，其他物品选填")
        List<String> preparationItems,

        @Schema(description = "准备完成说明")
        @Size(max = 1000, message = "准备说明长度不能超过 1000")
        String preparationDescription,

        @Schema(description = "分配方式：DESIGNATED/RANDOM")
        @NotBlank(message = "分配方式不能为空")
        String assignType,

        @Schema(description = "指定被派人标识，指定方式必填")
        Long assigneeId,

        @Schema(description = "追加备注")
        @Size(max = 1000, message = "备注长度不能超过 1000")
        String remark
) {
}
