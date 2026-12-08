package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 调试单详情查询命令。
 * 打开详情时按当前权限重新校验，消息与待办本身不构成数据授权。
 *
 * @param orderNo 调试单号
 */
@Schema(description = "调试单详情查询")
public record DebugDetailCommand(
        @Schema(description = "调试单号")
        @NotBlank(message = "调试单号不能为空")
        String orderNo
) {
}
