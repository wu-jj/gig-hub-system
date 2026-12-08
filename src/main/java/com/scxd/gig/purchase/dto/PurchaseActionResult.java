package com.scxd.gig.purchase.dto;

import com.scxd.gig.idempotency.IdempotentResult;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 采购支线写动作结果。
 * 实现幂等结果接口：同一请求标识重试时直接返回首次成功结果快照，
 * 不重复生成采购版本、审批决定、待料区间或通知。
 *
 * @param purchaseNo      采购版本单号
 * @param groupNo         采购组号
 * @param version         申请版本
 * @param repairNo        关联维修单号
 * @param status          动作后状态
 * @param businessVersion 动作后业务版本
 * @param repairStatus    动作后关联维修单状态，采购动作不改变维修状态时保持原值
 * @param operationNo     本次动作的操作流水
 * @param occurredAt      业务生效时间
 */
@Schema(description = "采购支线写动作结果")
public record PurchaseActionResult(
        @Schema(description = "采购版本单号")
        String purchaseNo,

        @Schema(description = "采购组号")
        String groupNo,

        @Schema(description = "申请版本")
        Integer version,

        @Schema(description = "关联维修单号")
        String repairNo,

        @Schema(description = "动作后状态")
        String status,

        @Schema(description = "动作后业务版本")
        Integer businessVersion,

        @Schema(description = "动作后关联维修单状态")
        String repairStatus,

        @Schema(description = "本次动作的操作流水")
        String operationNo,

        @Schema(description = "业务生效时间")
        LocalDateTime occurredAt
) implements IdempotentResult {

    @Override
    public String businessNo() {
        return purchaseNo;
    }

    public static PurchaseActionResult of(PurchaseOrder order,
                                          String repairStatus,
                                          String operationNo,
                                          LocalDateTime occurredAt) {
        return new PurchaseActionResult(
                order.getPurchaseNo(),
                order.getGroupNo(),
                order.getVersion(),
                order.getRepairNo(),
                order.getStatus().name(),
                order.getBusinessVersion(),
                repairStatus,
                operationNo,
                occurredAt
        );
    }
}
