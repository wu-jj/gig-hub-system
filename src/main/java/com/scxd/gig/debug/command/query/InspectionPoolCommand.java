package com.scxd.gig.debug.command.query;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * 本车间待检池查询命令。
 * 本车间主任可只读全部待检轮次，检验员仅查看未领取及本人已领取的轮次。
 *
 * @param orderNo       调试单号
 * @param productId     产品
 * @param processId     工序
 * @param machineId     机台
 * @param claimState    领取状态：UNCLAIMED 未领取 / MINE 本人已领取 / CLAIMED 已领取 / ALL 可见范围内全部
 * @param submittedFrom 送检日期起（含）
 * @param submittedTo   送检日期止（含）
 * @param product       产品型号快照关键字
 * @param process       工序名称快照关键字
 * @param machine       机台号或名称快照关键字
 */
@Schema(description = "本车间待检池查询条件")
public record InspectionPoolCommand(
        @Schema(description = "调试单号")
        String orderNo,

        @Schema(description = "产品标识")
        Long productId,

        @Schema(description = "工序标识")
        Long processId,

        @Schema(description = "机台标识")
        Long machineId,

        @Schema(description = "领取状态：UNCLAIMED/MINE/CLAIMED/ALL")
        String claimState,

        @Schema(description = "送检日期起")
        LocalDate submittedFrom,

        @Schema(description = "送检日期止")
        LocalDate submittedTo,

        @Schema(description = "产品型号关键字")
        String product,

        @Schema(description = "工序名称关键字")
        String process,

        @Schema(description = "机台号或名称关键字")
        String machine
) {
}
