package com.scxd.gig.repair.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 维修单详情命令。
 *
 * @param repairNo 维修单号
 */
@Schema(description = "维修单详情查询")
public record RepairDetailCommand(
        @Schema(description = "维修单号")
        @NotBlank(message = "维修单号不能为空")
        String repairNo
) {
}
