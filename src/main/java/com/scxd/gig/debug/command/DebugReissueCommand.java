package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 处理现场反馈并原单重派命令。
 * 准备处理与新派发一起成功后才关闭该反馈；原单号、首次派单时间、
 * 旧照片以及当前调试轮和返工标记全部保留，重派不增加工单数。
 *
 * @param requestId              客户端请求标识
 * @param orderNo                调试单号
 * @param businessVersion        当前业务版本
 * @param feedbackNo             待处理的现场反馈编号
 * @param preparationItems       本次确认的准备项目
 * @param resolutionDescription  准备处理说明，逐项说明已完成情况
 * @param assignType             分配方式：DESIGNATED 指定 / RANDOM 随机
 * @param assigneeId             指定被派人，指定方式必填
 * @param remark                 追加备注，选填
 */
@Schema(description = "处理现场反馈并原单重派")
public record DebugReissueCommand(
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

        @Schema(description = "待处理的现场反馈编号")
        @NotBlank(message = "现场反馈编号不能为空")
        String feedbackNo,

        @Schema(description = "必选机台清扫、机台可作业、刀具、夹具，其他物品选填")
        List<String> preparationItems,

        @Schema(description = "准备处理说明")
        @NotBlank(message = "准备处理说明不能为空")
        @Size(max = 1000, message = "准备处理说明长度不能超过 1000")
        String resolutionDescription,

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
