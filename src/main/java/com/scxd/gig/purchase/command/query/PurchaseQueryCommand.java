package com.scxd.gig.purchase.command.query;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * 采购列表查询命令。
 * 数据范围先按角色与车间过滤，再按下列条件筛选；采购按申请提交日期分组与排序。
 *
 * @param status        采购版本状态
 * @param repairNo      关联维修单号
 * @param groupNo       采购组号
 * @param requesterId   申请维修员
 * @param approverId    作出批准或驳回决定的审批人
 * @param itemKeyword   物品名称或规格关键词
 * @param keyword       采购号、组号或维修单号关键词
 * @param submittedFrom 申请日期起（含）
 * @param submittedTo   申请日期止（含）
 * @param latestOnly    是否只看各采购组的最新版本，统计有效采购时用于避免旧版本重复计数
 */
@Schema(description = "采购列表查询条件")
public record PurchaseQueryCommand(
        @Schema(description = "采购版本状态")
        String status,

        @Schema(description = "关联维修单号")
        String repairNo,

        @Schema(description = "采购组号")
        String groupNo,

        @Schema(description = "申请维修员标识")
        Long requesterId,

        @Schema(description = "审批人标识")
        Long approverId,

        @Schema(description = "物品名称或规格关键词")
        String itemKeyword,

        @Schema(description = "采购号、组号或维修单号关键词")
        String keyword,

        @Schema(description = "申请日期起")
        LocalDate submittedFrom,

        @Schema(description = "申请日期止")
        LocalDate submittedTo,

        @Schema(description = "是否只看各采购组的最新版本")
        Boolean latestOnly
) {
}
