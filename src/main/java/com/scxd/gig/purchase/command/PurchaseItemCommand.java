package com.scxd.gig.purchase.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 采购物品明细行。
 * 新申请和驳回重提均按正整数填写数量，用途选填。历史版本不经过本命令。
 *
 * @param name          物品名称
 * @param specification 规格型号，无型号也需填写适用规格说明
 * @param quantity      数量，最多九位正整数
 * @param unit          单位，空值按件处理
 * @param purpose       用途，可选填关联维修用途
 */
@Schema(description = "采购物品明细行")
public record PurchaseItemCommand(
        @Schema(description = "物品名称")
        @NotBlank(message = "物品名称不能为空")
        @Size(max = 100, message = "物品名称不能超过 100 个字符")
        String name,

        @Schema(description = "规格型号")
        @NotBlank(message = "规格型号不能为空")
        @Size(max = 200, message = "规格型号不能超过 200 个字符")
        String specification,

        @Schema(description = "数量，正整数", minimum = "1", maximum = "999999999")
        @NotNull(message = "数量不能为空")
        @DecimalMin(value = "1", message = "数量必须为正整数")
        @Digits(integer = 9, fraction = 0, message = "数量须为不超过 9 位的正整数")
        BigDecimal quantity,

        @Schema(description = "单位")
        @Size(max = 20, message = "单位不能超过 20 个字符")
        String unit,

        @Schema(description = "用途，选填")
        @Size(max = 500, message = "用途不能超过 500 个字符")
        String purpose
) {
    /** 兼容旧客户端发送的 2.0 和历史整件数 2.000，实际小数不做舍入。 */
    public PurchaseItemCommand {
        if (quantity != null && quantity.scale() > 0) {
            quantity = quantity.stripTrailingZeros();
        }
        unit = unit == null || unit.isBlank() ? "件" : unit.strip();
        // 原用途列非空，未填写时留空，不代填用途或改动历史表结构。
        purpose = purpose == null ? "" : purpose.strip();
    }

    /** 供服务层逐行复核，保留错误行号。 */
    public boolean validQuantity() {
        return quantity != null && quantity.signum() > 0 && quantity.scale() <= 0
                && quantity.compareTo(BigDecimal.valueOf(999_999_999)) <= 0;
    }
}
