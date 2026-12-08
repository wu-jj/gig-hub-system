package com.scxd.gig.purchase.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 登记采购命令。
 * 由本车间维修主管在已批准后执行，记录采购开始、经办人与说明。
 *
 * @param requestId       客户端请求唯一标识
 * @param purchaseNo      采购版本单号
 * @param businessVersion 已知业务版本
 * @param description     采购说明，选填
 */
@Schema(description = "登记采购")
public record PurchaseProcureCommand(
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

        @Schema(description = "采购说明")
        @Size(max = 1000, message = "采购说明不能超过 1000 个字符")
        String description
) {
}
