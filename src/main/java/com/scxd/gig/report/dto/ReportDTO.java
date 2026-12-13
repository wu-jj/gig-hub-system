package com.scxd.gig.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 双看板同一快照的指标、分组及明细。分页只限制明细，图表不按当页数据推算。 */
@Schema(description = "统计分析结果")
public record ReportDTO(
        @Schema(description = "业务类型") String domain,
        @Schema(description = "快照查询时间") LocalDateTime asOf,
        @Schema(description = "汇总指标") List<Metric> metrics,
        @Schema(description = "可下钻的维度分组") List<Group> groups,
        @Schema(description = "当前下钻条件下的明细总数") long total,
        @Schema(description = "当前页码") int page,
        @Schema(description = "原单明细") List<Row> rows
) {
    /** 无分母或缺少采集值时返回空值，保留样本数量供核对。 */
    @Schema(name = "ReportMetric", description = "统计指标及计算口径")
    public record Metric(
            @Schema(description = "下钻指标键") String key,
            @Schema(description = "指标名称") String label,
            @Schema(description = "统计值，可为空") BigDecimal value,
            @Schema(description = "计量单位") String unit,
            @Schema(description = "有效样本量") Long samples,
            @Schema(description = "口径说明") String description
    ) {}

    /** 分组维度及其全部可见数据点。 */
    @Schema(name = "ReportGroup", description = "统计维度")
    public record Group(
            @Schema(description = "维度编码") String dimension,
            @Schema(description = "分组名称") String title,
            @Schema(description = "分组明细") List<Entry> entries
    ) {}

    /** 分组键与展示名分开，防止同名人员或物品下钻时串组。 */
    @Schema(name = "ReportEntry", description = "统计分组明细")
    public record Entry(
            @Schema(description = "分组标识") String key,
            @Schema(description = "分组名称") String label,
            @Schema(description = "数量") long count,
            @Schema(description = "已完成数量，无此口径时为空") Long completed,
            @Schema(description = "分组补充信息") String detail
    ) {}

    /** 一条主单或采购版本明细，原始轮次和物品另表导出。 */
    @Schema(name = "ReportRow", description = "统计下钻原单")
    public record Row(
            @Schema(description = "业务单号") String no,
            @Schema(description = "所属车间") String workshop,
            @Schema(description = "工单对象或物品摘要") String subject,
            @Schema(description = "归属人员") String employee,
            @Schema(description = "当前业务状态") String status,
            @Schema(description = "统计归属时间") LocalDateTime date,
            @Schema(description = "关键业务信息") String detail,
            @Schema(description = "计时异常说明") String anomaly
    ) {}
}
