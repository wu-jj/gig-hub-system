package com.scxd.gig.report.dto;

import java.util.List;

/** 一次统计的计算结果，普通页面查询不生成额外的导出工作表。 */
public record ReportResult(ReportDTO report, List<ReportSheet> sheets) {
}
