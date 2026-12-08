package com.scxd.gig.purchase.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 采购任一审批命令。
 * 同车间主任或维修主管均可处理，首个有效决定即生效，另一人只可查看结果。
 * 驳回必须填写原因；同一版本只产生一次有效审批决定。
 *
 * @param requestId       客户端请求唯一标识
 * @param purchaseNo      采购版本单号
 * @param businessVersion 已知业务版本，用于识别过期版本请求
 * @param result          审批决定 APPROVED/REJECTED
 * @param reason          审批原因，驳回必填
 */
@Schema(description = "采购任一审批")
public record PurchaseApproveCommand(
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

        @Schema(description = "审批决定：APPROVED/REJECTED")
        @NotBlank(message = "审批决定不能为空")
        String result,

        @Schema(description = "审批原因，驳回必填")
        @Size(max = 1000, message = "审批原因不能超过 1000 个字符")
        String reason
) {
}
