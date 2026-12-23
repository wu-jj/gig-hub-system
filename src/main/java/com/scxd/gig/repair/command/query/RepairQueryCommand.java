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
 * @param keyword        单号、机台号、对象编号或名称、故障说明关键词
 * @param dispatchedFrom 报修日期起（含）
 * @param dispatchedTo   报修日期止（含）
 * @param excludeWaitAccept 按主单状态排除待接单，兼容旧版客户端
 * @param personalScope 本人任务范围，人员身份由服务端取得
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

        @Schema(description = "单号、机台号、对象编号或名称、故障说明关键词")
        String keyword,

        @Schema(description = "报修日期起")
        LocalDate dispatchedFrom,

        @Schema(description = "报修日期止")
        LocalDate dispatchedTo,

        @Schema(description = "排除待接单")
        Boolean excludeWaitAccept,

        @Schema(description = "本人任务范围：GENERAL 全部参与、INBOX 待接、ASSIGNED 已接")
        PersonalScope personalScope
) {
    /** 协作接单独立于主单状态。未指定时沿用常规列表筛选。 */
    public enum PersonalScope { GENERAL, INBOX, ASSIGNED }
}
