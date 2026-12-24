package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 保存待准备命令。
 * 保存成功即固化本次任务内容并生成单号；准备未完成进入待准备，不产生派单时间。
 * 准备已齐备的新单在保存后调用发布动作，由发布动作追加准备完成确认与派发批次。
 *
 * @param requestId              客户端请求标识，同一意图重试保持不变
 * @param machineId              调试机台，只可选择本车间启用机台
 * @param productId              调试产品
 * @param processId              调试工序
 * @param programDescription     程序调试说明
 * @param preparationItems       旧客户端提交的缺项，和已准备项目二选一
 * @param preparedItems          本次已准备好的项目，空列表表示尚无准备项，保存后仍待主任确认
 * @param preparationDescription 准备说明，明确缺什么、需要处理什么
 * @param expectedAt             期望完成时间，选填
 * @param remark                 派单备注，选填
 * @param sourceOrderNo          关联重建时的已作废调试单号，与原单版本同时提供
 * @param sourceBusinessVersion  关联重建时的原单业务版本
 */
@Schema(description = "保存调试单待准备")
public record DebugOrderCreateCommand(
        @Schema(description = "客户端请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "调试机台标识")
        @NotNull(message = "调试机台不能为空")
        Long machineId,

        @Schema(description = "调试产品标识")
        @NotNull(message = "调试产品不能为空")
        Long productId,

        @Schema(description = "调试工序标识")
        @NotNull(message = "调试工序不能为空")
        Long processId,

        @Schema(description = "程序调试说明")
        @Size(max = 1000, message = "程序调试说明长度不能超过 1000")
        String programDescription,

        @Schema(description = "原客户端的准备缺项，不能与 preparedItems 同传")
        List<String> preparationItems,

        @Schema(description = "已准备项目，含自定义项目。仅保存进度，不直接派单")
        List<String> preparedItems,

        @Schema(description = "准备说明")
        @NotBlank(message = "准备说明不能为空")
        @Size(max = 1000, message = "准备说明长度不能超过 1000")
        String preparationDescription,

        @Schema(description = "期望完成时间，ISO-8601 日期或日期时间")
        String expectedAt,

        @Schema(description = "派单备注")
        @Size(max = 1000, message = "备注长度不能超过 1000")
        String remark,

        @Schema(description = "已作废的原调试单号，仅关联重建时与原单业务版本一并提交")
        @Size(max = 32, message = "原调试单号长度不能超过 32")
        String sourceOrderNo,

        @Schema(description = "原调试单业务版本，仅关联重建时与原单号一并提交")
        Integer sourceBusinessVersion
) {
}
