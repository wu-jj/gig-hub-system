package com.scxd.gig.report.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.dto.ReportSheet;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 重新打开实际生成的 XLSX，校验工作簿结构与单元格类型，不依赖 Excel 客户端。 */
class ReportWorkbookTest {
    private final ReportWorkbook writer = new ReportWorkbook();
    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);
    private static final LocalDateTime SNAPSHOT = DAY.atTime(17, 16, 15);

    @Test
    @DisplayName("导出全量下钻明细，超过流式窗口和查询页大小后首尾行、分组及口径仍完整")
    void completeSnapshot() throws IOException {
        var rows = IntStream.rangeClosed(1, 205).mapToObj(i -> List.<Object>of("WX-" + i, i)).toList();
        var sheet = new ReportSheet("维修单", List.of("维修单号", "工时（分钟）"), rows);
        var empty = new ReportSheet("维修轮次", List.of("维修单号", "轮次"), List.of());
        try (var book = read(query(null), report(205, sheet, empty))) {
            assertThat(book.getNumberOfSheets()).isEqualTo(3);
            var summary = book.getSheetAt(0);
            assertThat(summary.getSheetName()).isEqualTo("统计摘要");
            assertThat(summary.getRow(4).getCell(2).getStringCellValue()).isEqualTo("维修");
            assertThat(summary.getRow(4).getCell(4).getLocalDateTimeCellValue()).isEqualTo(SNAPSHOT);
            assertThat(summary.getRow(4).getCell(6).getStringCellValue()).isEqualTo("本车间");
            assertThat(summary.getRow(5).getCell(2).getLocalDateTimeCellValue().toLocalDate()).isEqualTo(DAY);
            assertThat(summary.getRow(6).getCell(2).getStringCellValue()).isEqualTo(Long.toString(Long.MAX_VALUE));
            assertThat(summary.getRow(8).getCell(6).getStringCellValue()).isEqualTo("=1+2");
            assertThat(summary.getRow(9).getCell(2).getNumericCellValue()).isEqualTo(205);
            assertThat(summary.getRow(9).getCell(4).getStringCellValue()).contains("主修人员", "张工");
            assertThat(summary.getRow(9).getCell(6).getStringCellValue()).isEqualTo("0008");
            assertThat(summary.getRow(13).getCell(2).getNumericCellValue()).isEqualTo(25.25);
            assertThat(summary.getRow(13).getCell(6).getStringCellValue()).isEqualTo("首轮接单至到岗");
            assertThat(summary.getRow(14).getCell(2, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL)).isNull();
            assertThat(summary.getRow(17).getCell(2).getStringCellValue()).isEqualTo("张工");
            assertThat(summary.getRow(17).getCell(3).getNumericCellValue()).isEqualTo(205);

            var main = book.getSheetAt(1);
            assertThat(main.getSheetName()).isEqualTo("维修单");
            assertThat(main.getPaneInformation().isFreezePane()).isTrue();
            assertThat(main.getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A1:B206");
            assertThat(main.getLastRowNum()).isEqualTo(205);
            assertThat(main.getRow(1).getCell(0).getStringCellValue()).isEqualTo("WX-1");
            assertThat(main.getRow(205).getCell(0).getStringCellValue()).isEqualTo("WX-205");
            assertThat(book.getSheetAt(2).getPhysicalNumberOfRows()).isEqualTo(1);
            assertThat(book.getSheetAt(2).getRow(0).getCell(1).getStringCellValue()).isEqualTo("轮次");
        }
    }

    @Test
    @DisplayName("文本前缀不产生公式，日期、精确小数、长编号、空白及零值可区分")
    void cellTypes() throws IOException {
        var values = Arrays.<Object>asList("=1+2", "+123", "-123", "@SUM(A1)", "00007", Long.MAX_VALUE,
                new BigDecimal("123456789012345.6789"), new BigDecimal("12.375"), DAY, SNAPSHOT, null, 0, true);
        var labels = List.of("名称", "规格", "描述", "备注", "工号", "人员编号", "实测", "数量", "日期", "时间", "缺失", "次数", "有效");
        var data = new ReportSheet("原始数据", labels, List.of(values));
        try (var book = read(query("RESPONSE_AVG"), report(1, data))) {
            assertThat(book.getSheetAt(0).getRow(9).getCell(4).getStringCellValue()).isEqualTo("平均响应");
            var row = book.getSheetAt(1).getRow(1);
            for (int i = 0; i < 7; i++) {
                assertThat(row.getCell(i).getCellType()).isEqualTo(CellType.STRING);
                assertThat(row.getCell(i).getStringCellValue()).isEqualTo(values.get(i).toString());
            }
            assertThat(row.getCell(7).getNumericCellValue()).isEqualTo(12.375);
            assertThat(DateUtil.isCellDateFormatted(row.getCell(8))).isTrue();
            assertThat(row.getCell(8).getLocalDateTimeCellValue().toLocalDate()).isEqualTo(DAY);
            assertThat(row.getCell(9).getLocalDateTimeCellValue()).isEqualTo(SNAPSHOT);
            assertThat(row.getCell(10, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL)).isNull();
            assertThat(row.getCell(11).getNumericCellValue()).isZero();
            assertThat(row.getCell(12).getBooleanCellValue()).isTrue();
        }
    }

    @Test
    @DisplayName("超长备注按单元格切分后可无损拼接，原工作表顺序和业务行数不变")
    void longText() throws IOException {
        int max = SpreadsheetVersion.EXCEL2007.getMaxTextLength();
        StringBuilder source = new StringBuilder();
        for (int i = 0; source.length() < max; i++) source.append("记录").append(i);
        String content = source.substring(0, max - 1) + "𠮷" + source;
        var first = new ReportSheet("原始记录", List.of("备注"), List.of(List.of(content)));
        var last = new ReportSheet("其他记录", List.of("说明"), List.of(List.of("完整")));
        try (var book = read(query(null), report(1, first, last))) {
            assertThat(book.getSheetName(2)).isEqualTo("其他记录");
            assertThat(book.getSheetAt(1).getLastRowNum()).isEqualTo(1);
            assertThat(book.getSheetAt(1).getRow(1).getCell(0).getStringCellValue()).contains("长文本明细");
            var overflow = book.getSheetAt(3);
            StringBuilder restored = new StringBuilder();
            for (int i = 1; i <= overflow.getLastRowNum(); i++) {
                var row = overflow.getRow(i);
                assertThat(row.getCell(0).getStringCellValue()).isEqualTo("原始记录");
                assertThat(row.getCell(1).getStringCellValue()).isEqualTo("A2");
                assertThat(row.getCell(2).getNumericCellValue()).isEqualTo(i);
                restored.append(row.getCell(3).getStringCellValue());
            }
            assertThat(restored.toString()).isEqualTo(content);
        }
    }

    @Test
    @DisplayName("空查询保留摘要与原单表头，不伪造数据行")
    void emptyExport() throws IOException {
        var empty = new ReportDTO("REPAIR", SNAPSHOT, List.of(), List.of(), 0, 1, List.of());
        var sheet = new ReportSheet("维修单", List.of("维修单号"), List.of());
        try (var book = read(query(null), new ReportResult(empty, List.of(sheet)))) {
            assertThat(book.getSheetAt(0).getRow(9).getCell(2).getNumericCellValue()).isZero();
            assertThat(book.getSheetAt(1).getPhysicalNumberOfRows()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("工作表名称、行列数和列对应关系不合法时拒绝导出")
    void rejectsInvalidSheet() {
        for (String name : List.of("统计摘要", "非法/名称", "过".repeat(32), " ")) {
            reject(new ReportSheet(name, List.of("编号"), List.of()));
        }
        reject(new ReportSheet("A", List.of("编号"), List.of()), new ReportSheet("a", List.of("编号"), List.of()));
        reject(new ReportSheet("缺列", List.of("编号", "人员"), List.of(List.of("001"))));
        reject(new ReportSheet("无表头", List.of(), List.of()));
        reject(new ReportSheet("超宽", Collections.nCopies(16_385, "列"), List.of()));
        reject(new ReportSheet("超长", List.of("编号"), Collections.nCopies(1_048_576, List.of("001"))));
    }

    private void reject(ReportSheet... sheets) {
        assertThatThrownBy(() -> writer.write(query(null), report(0, sheets), "本车间"))
                .isInstanceOf(ServiceException.class);
    }

    private XSSFWorkbook read(ReportQuery query, ReportResult result) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(writer.write(query, result, "本车间")));
    }

    private ReportQuery query(String metric) {
        return new ReportQuery("REPAIR", DAY, DAY, "DAY", Long.MAX_VALUE, null, "车床", "张工",
                null, null, "机械", "EQUIPMENT", "=1+2", metric, metric == null ? "EMPLOYEE" : null,
                metric == null ? "0008" : null, 2);
    }

    private ReportResult report(long total, ReportSheet... sheets) {
        var metrics = List.of(
                new ReportDTO.Metric("RESPONSE_AVG", "平均响应", new BigDecimal("25.25"), "分钟", 4L, "首轮接单至到岗"),
                new ReportDTO.Metric("CYCLE_AVG", "平均周期", null, "分钟", 0L, "成功单报修至确认"));
        var entry = new ReportDTO.Entry("0008", "张工", total, null, "维修");
        var group = new ReportDTO.Group("EMPLOYEE", "主修人员", List.of(entry));
        return new ReportResult(new ReportDTO("REPAIR", SNAPSHOT, metrics, List.of(group), total, 2, List.of()),
                List.of(sheets));
    }
}
