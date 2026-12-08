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
 * 每行必须完整：名称、规格、数量与用途缺一不可，数量必须为正数。
 * 单位建议填写，便于解释数量；小数精度与是否只允许整件见需求待确认项 Q-08。
 *
 * @param name          物品名称
 * @param specification 规格型号，无型号也需填写适用规格说明
 * @param quantity      数量，正数
 * @param unit          单位，如件、个、套、米
 * @param purpose       用途，描述关联维修用途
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

        @Schema(description = "数量，正数")
        @NotNull(message = "数量不能为空")
        @DecimalMin(value = "0.001", message = "数量必须为正数")
        @Digits(integer = 9, fraction = 3, message = "数量最多保留 3 位小数")
        BigDecimal quantity,

        @Schema(description = "单位")
        @Size(max = 20, message = "单位不能超过 20 个字符")
        String unit,

        @Schema(description = "用途")
        @NotBlank(message = "用途不能为空")
        @Size(max = 500, message = "用途不能超过 500 个字符")
        String purpose
) {
}
