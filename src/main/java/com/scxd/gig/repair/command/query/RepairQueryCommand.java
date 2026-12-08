package com.scxd.gig.repair.command.query;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * 维修单列表查询命令。
 * 数据范围先按角色与车间过滤，再按下列条件筛选；维修单按报修派工日期分组与排序。
 *
 * @param status         维修状态
 * @param objectType     维修对象类型 EQUIPMENT/FIXTURE
 * @param machineId      机台
 * @param fixtureAssetId 检具
 * @param faultType      故障分类编码
 * @param assigneeId     被派维修员
 * @param urgency        紧急程度
 * @param keyword        单号、机台号或对象名称关键词
 * @param dispatchedFrom 报修日期起（含）
 * @param dispatchedTo   报修日期止（含）
 */
@Schema(description = "维修单列表查询条件")
public record RepairQueryCommand(
        @Schema(description = "维修状态")
        String status,

        @Schema(description = "维修对象类型：EQUIPMENT/FIXTURE")
        String objectType,

        @Schema(description = "机台标识")
        Long machineId,

        @Schema(description = "检具标识")
        Long fixtureAssetId,

        @Schema(description = "故障分类编码")
        String faultType,

        @Schema(description = "被派维修员标识")
        Long assigneeId,

        @Schema(description = "紧急程度：NORMAL/URGENT")
        String urgency,

        @Schema(description = "单号、机台号或对象名称关键词")
        String keyword,

        @Schema(description = "报修日期起")
        LocalDate dispatchedFrom,

        @Schema(description = "报修日期止")
        LocalDate dispatchedTo
) {
}
