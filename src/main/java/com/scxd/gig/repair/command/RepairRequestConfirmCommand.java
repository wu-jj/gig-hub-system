package com.scxd.gig.repair.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 请求主任到场确认命令。
 * 只有本轮到岗照与完工照齐全后才可发出；发出请求不等于主任确认成功。
 *
 * @param requestId       请求标识
 * @param repairNo        维修单号
 * @param roundNo         当前维修轮次
 * @param businessVersion 当前业务版本
 * @param remark          请求说明，选填
 */
@Schema(description = "请求主任到场确认")
public record RepairRequestConfirmCommand(
        @Schema(description = "请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "维修单号")
        @NotBlank(message = "维修单号不能为空")
        String repairNo,

        @Schema(description = "当前维修轮次")
        @NotNull(message = "维修轮次不能为空")
        Integer roundNo,

        @Schema(description = "当前业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion,

        @Schema(description = "请求说明")
        @Size(max = 1000, message = "请求说明长度不能超过 1000")
        String remark
) {
}
