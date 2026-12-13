package com.scxd.gig.debug.command.query;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * 本车间待检池查询命令。
 * 池中返回未领取任务及本人已领取任务，其他人已领取项退出可领取范围。
 *
 * @param orderNo       调试单号
 * @param productId     产品
 * @param processId     工序
 * @param machineId     机台
 * @param claimState    领取状态：UNCLAIMED 未领取 / MINE 本人已领取 / ALL 两者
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

        @Schema(description = "领取状态：UNCLAIMED/MINE/ALL")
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
