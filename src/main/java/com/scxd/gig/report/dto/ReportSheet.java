package com.scxd.gig.report.dto;

import java.util.List;

/** 内部导出工作表。按列顺序提供原始数值、时间或文本，空值保留空单元格。 */
public record ReportSheet(String name, List<String> headers, List<List<Object>> rows) {
}
