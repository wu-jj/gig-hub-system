package com.scxd.gig.debug.command.query;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * 调试单列表查询命令。
 * 数据范围先按角色与车间过滤，再按下列条件筛选；
 * 未派待准备单没有首次派单时间，按创建日期分组并在返回结果中明确标注。
 *
 * @param status            工单状态
 * @param preparationStatus 当前准备结果
 * @param machineId         机台
 * @param lineId            产线
 * @param productId         产品
 * @param processId         工序
 * @param assigneeId        当前调试员
 * @param keyword           单号、机台号或名称、产品型号、工序名称关键词
 * @param dispatchedFrom    首次派单日期起（含）
 * @param dispatchedTo      首次派单日期止（含）
 * @param createdFrom       创建日期起（含）
 * @param createdTo         创建日期止（含）
 * @param excludeWaitAccept 排除待接单，用于已接任务列表
 * @param product           产品型号快照关键字
 * @param process           工序名称快照关键字
 * @param machine           机台号或名称快照关键字
 */
@Schema(description = "调试单列表查询条件")
public record DebugQueryCommand(
        @Schema(description = "工单状态")
        String status,

        @Schema(description = "当前准备结果：UNFINISHED/COMPLETED")
        String preparationStatus,

        @Schema(description = "机台标识")
        Long machineId,

        @Schema(description = "产线标识")
        Long lineId,

        @Schema(description = "产品标识")
        Long productId,

        @Schema(description = "工序标识")
        Long processId,

        @Schema(description = "当前调试员标识")
        Long assigneeId,

        @Schema(description = "单号、机台号或名称、产品型号、工序名称关键词")
        String keyword,

        @Schema(description = "首次派单日期起")
        LocalDate dispatchedFrom,

        @Schema(description = "首次派单日期止")
        LocalDate dispatchedTo,

        @Schema(description = "创建日期起")
        LocalDate createdFrom,

        @Schema(description = "创建日期止")
        LocalDate createdTo,

        @Schema(description = "排除待接单")
        Boolean excludeWaitAccept,

        @Schema(description = "产品型号关键字")
        String product,

        @Schema(description = "工序名称关键字")
        String process,

        @Schema(description = "机台号或名称关键字")
        String machine
) {
}
