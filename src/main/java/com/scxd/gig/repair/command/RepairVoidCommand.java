package com.scxd.gig.repair.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 维修单作废命令。
 * 仅非终态可作废，原因必填，原记录与采购全部保留；
 * 存在未处置采购时的作废规则见需求待确认项 Q-09。
 *
 * @param relatedRepairNo 重复报修关联原单号
 * @param requestId       请求标识
 * @param repairNo        维修单号
 * @param businessVersion 当前业务版本
 * @param reason          作废原因
 */
@Schema(description = "维修单作废")
public record RepairVoidCommand(
        @Schema(description = "请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "维修单号")
        @NotBlank(message = "维修单号不能为空")
        String repairNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion,

        @Schema(description = "作废原因")
        @NotBlank(message = "作废原因不能为空")
        @Size(max = 1000, message = "作废原因长度不能超过 1000")
        String reason,

        @Schema(description = "重复报修时保留的原单号")
        @Size(max = 32, message = "关联单号不能超过 32 个字符")
        String relatedRepairNo
) {
}
