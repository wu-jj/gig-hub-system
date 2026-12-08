package com.scxd.gig.purchase.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 采购详情命令。
 * 打开详情时按当前权限重新校验，不依赖列表缓存。
 *
 * @param purchaseNo 采购版本单号
 */
@Schema(description = "采购详情查询")
public record PurchaseDetailCommand(
        @Schema(description = "采购版本单号")
        @NotBlank(message = "采购单号不能为空")
        @Size(max = 32, message = "采购单号不能超过 32 个字符")
        String purchaseNo
) {
}
