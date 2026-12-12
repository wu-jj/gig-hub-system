package com.scxd.gig.repair.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 维修单计时响应。
 *
 * <p>口径：响应时长＝首轮到岗－首轮接单；维修工时＝各已完工轮到岗至完工之和，包含待料；
 * 待料时长＝已结束区间取并集，重叠只算一次；修复周期＝主任确认成功－报修派工；
 * 停机时长只使用独立停机字段，缺值表示未采集，不得用维修工时替代。
 * 起止倒置的时长不参与计算，异常原因与原始时间一并供核查。</p>
 */
@Schema(description = "维修单计时")
public record RepairTimingDTO(
        @Schema(description = "响应时长（分钟），首轮到岗－首轮接单；时间不全为空")
        Long responseMinutes,
        @Schema(description = "已完工轮维修工时合计（分钟），包含待料")
        Long repairMinutes,
        @Schema(description = "进行中轮已历时（分钟），不计入已完工合计")
        Long currentRoundElapsedMinutes,
        @Schema(description = "已结束待料区间并集时长（分钟）")
        Long waitMinutes,
        @Schema(description = "未结束待料区间暂估时长（分钟）")
        Long openWaitMinutes,
        @Schema(description = "是否存在未结束的待料区间")
        boolean hasOpenWait,
        @Schema(description = "修复周期（分钟），仅维修成功单据有值")
        Long cycleMinutes,
        @Schema(description = "独立停机时长（分钟），未采集为空")
        Long downtimeMinutes,
        @Schema(description = "是否存在计时异常")
        boolean abnormal,
        @Schema(description = "计时异常说明，无异常时为空列表")
        List<String> anomalies
) {
}
