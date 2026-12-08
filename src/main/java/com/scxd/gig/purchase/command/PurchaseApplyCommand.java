package com.scxd.gig.purchase.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 采购申请与驳回后新版本重提命令。
 *
 * <p>首次申请不传 previousPurchaseNo，服务端生成新采购组与版本 1；
 * 驳回后重提必须传入上一已驳回版本单号，服务端沿用原采购组并递增版本，
 * 旧版本的明细、审批决定与驳回原因保持不变。</p>
 *
 * @param requestId           客户端请求唯一标识，用于写动作幂等
 * @param repairNo            关联维修单号，由当前任务自动带入
 * @param roundNo             发起采购时的维修轮次
 * @param previousPurchaseNo  上一已驳回版本单号，重提时必填
 * @param items               物品明细，至少一行
 * @param remark              申请说明
 */
@Schema(description = "采购申请与重提")
public record PurchaseApplyCommand(
        @Schema(description = "客户端请求唯一标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识不能超过 64 个字符")
        String requestId,

        @Schema(description = "关联维修单号")
        @NotBlank(message = "维修单号不能为空")
        @Size(max = 32, message = "维修单号不能超过 32 个字符")
        String repairNo,

        @Schema(description = "发起采购时的维修轮次")
        @NotNull(message = "维修轮次不能为空")
        Integer roundNo,

        @Schema(description = "上一已驳回版本单号，重提时必填")
        @Size(max = 32, message = "上一版本单号不能超过 32 个字符")
        String previousPurchaseNo,

        @Schema(description = "物品明细，至少一行")
        @NotEmpty(message = "采购物品至少填写一行")
        @Valid
        List<PurchaseItemCommand> items,

        @Schema(description = "申请说明")
        @Size(max = 1000, message = "申请说明不能超过 1000 个字符")
        String remark
) {
}
