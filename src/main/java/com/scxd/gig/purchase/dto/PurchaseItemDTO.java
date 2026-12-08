package com.scxd.gig.purchase.dto;

import com.scxd.gig.purchase.entity.PurchaseItem;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * 采购物品明细响应。
 * 行序按申请提交顺序保留，不做合并或重排。
 *
 * @param seq           行序
 * @param name          物品名称
 * @param specification 规格型号
 * @param quantity      数量
 * @param unit          单位
 * @param purpose       用途
 */
@Schema(description = "采购物品明细")
public record PurchaseItemDTO(
        @Schema(description = "行序")
        Integer seq,

        @Schema(description = "物品名称")
        String name,

        @Schema(description = "规格型号")
        String specification,

        @Schema(description = "数量")
        BigDecimal quantity,

        @Schema(description = "单位")
        String unit,

        @Schema(description = "用途")
        String purpose
) {

    public static PurchaseItemDTO of(PurchaseItem item) {
        return new PurchaseItemDTO(
                item.getSeq(),
                item.getName(),
                item.getSpecification(),
                item.getQuantity(),
                item.getUnit(),
                item.getPurpose()
        );
    }
}
