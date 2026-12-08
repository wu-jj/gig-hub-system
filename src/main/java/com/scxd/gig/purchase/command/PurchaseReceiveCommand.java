package com.scxd.gig.purchase.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 确认领用命令。
 * 只能由原申请维修员本人确认，他人代领一律拒绝。
 * 领用后联动待料区间结束；同一维修单仍有其他未结束待料时，维修状态保持采购中。
 *
 * @param requestId       客户端请求唯一标识
 * @param purchaseNo      采购版本单号
 * @param businessVersion 已知业务版本
 * @param remark          领用说明，选填
 */
@Schema(description = "确认领用")
public record PurchaseReceiveCommand(
        @Schema(description = "客户端请求唯一标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识不能超过 64 个字符")
        String requestId,

        @Schema(description = "采购版本单号")
        @NotBlank(message = "采购单号不能为空")
        @Size(max = 32, message = "采购单号不能超过 32 个字符")
        String purchaseNo,

        @Schema(description = "已知业务版本")
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion,

        @Schema(description = "领用说明")
        @Size(max = 1000, message = "领用说明不能超过 1000 个字符")
        String remark
) {
}
