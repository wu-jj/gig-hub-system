package com.scxd.gig.report.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.dto.ReportSheet;
import com.scxd.gig.util.TimeUtil;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** 将同一次授权查询的汇总和全部下钻样本写入 XLSX，不重新查询数据，也不使用分页列表拼装明细。 */
@Component
public class ReportWorkbook {
    private static final SpreadsheetVersion EXCEL = SpreadsheetVersion.EXCEL2007;
    private static final String SUMMARY = "统计摘要";
    private static final String LONG_TEXT = "长文本明细";

    /** 每次导出独立创建流式工作簿。写入完成并关闭临时资源后才返回文件。 */
    public byte[] write(ReportQuery query, ReportResult result, String scopeLabel) {
        try (var book = new SXSSFWorkbook(100); var output = new ByteArrayOutputStream()) {
            book.setCompressTempFiles(true);
            validate(result);
            book.createSheet(SUMMARY);
            for (ReportSheet data : result.sheets()) book.createSheet(data.name());
            var writer = new Writer(book);
            writer.summary(query, result.report(), scopeLabel);
            for (ReportSheet data : result.sheets()) writer.detail(data);
            writer.finishLongText();
            book.write(output);
            return output.toByteArray();
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            var failure = new ServiceException("生成 Excel 报表失败，请稍后重试");
            failure.initCause(e);
            throw failure;
        }
    }

    /** 预先校验名称、表头及容量，禁止 POI 自动截短表名或只输出部分数据。 */
    private static void validate(ReportResult result) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.add(SUMMARY);
        names.add(LONG_TEXT);
        for (ReportSheet data : result.sheets()) {
            String name = data.name();
            if (name == null || name.isBlank() || !names.add(name)) {
                throw new ServiceException("报表工作表名称为空、重复或与保留名称冲突");
            }
            try {
                WorkbookUtil.validateSheetName(name);
            } catch (IllegalArgumentException e) {
                throw new ServiceException("工作表名称含非法字符或超过 31 个字符");
            }
            if (data.headers().isEmpty() || data.headers().size() > EXCEL.getMaxColumns()) {
                throw new ServiceException(name + "表头为空或超出 Excel 列数上限");
            }
            checkRows(name, 1L + data.rows().size());
        }
    }

    private static void checkRows(String name, long size) {
        if (size > EXCEL.getMaxRows()) throw new ServiceException(name + "超过 Excel 行数上限，请缩小查询范围");
    }

    /** 样式仅在当前工作簿内复用，避免大批量导出耗尽 Excel 样式数量。 */
    private static final class Writer {
        private final SXSSFWorkbook book;
        private final CellStyle heading;
        private final CellStyle header;
        private final CellStyle text;
        private final CellStyle number;
        private final CellStyle date;
        private final CellStyle dateTime;
        private Sheet longText;
        private int nextPart = 1;

        Writer(SXSSFWorkbook book) {
            this.book = book;
            heading = style(true, 14, null);
            heading.setBorderBottom(BorderStyle.THIN);
            heading.setBottomBorderColor(IndexedColors.BLUE_GREY.getIndex());
            header = style(true, 10, null);
            header.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setAlignment(HorizontalAlignment.CENTER);
            text = style(false, 10, "@");
            text.setWrapText(true);
            number = style(false, 10, "General");
            date = style(false, 10, "yyyy-mm-dd");
            dateTime = style(false, 10, "yyyy-mm-dd hh:mm:ss");
        }

        private CellStyle style(boolean bold, int size, String format) {
            var font = book.createFont();
            font.setFontName("微软雅黑");
            font.setFontHeightInPoints((short) size);
            font.setBold(bold);
            font.setColor(bold ? IndexedColors.DARK_BLUE.getIndex() : IndexedColors.BLACK.getIndex());
            var style = book.createCellStyle();
            style.setFont(font);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            if (format != null) style.setDataFormat(book.createDataFormat().getFormat(format));
            return style;
        }

        /** 汇总按全量筛选展示，主表及关联记录按下钻范围导出，人员等分组保留唯一标识。 */
        void summary(ReportQuery query, ReportDTO report, String scope) {
            Sheet sheet = book.getSheet(SUMMARY);
            sheet.setDisplayGridlines(false);
            widths(sheet, 2, 27, 26, 18, 23, 20, 54);
            String domain = switch (query.domain()) {
                case "DEBUG" -> "调试";
                case "REPAIR" -> "维修";
                case "PURCHASE" -> "采购";
                default -> throw new ServiceException("报表类型无效");
            };
            String period = switch (query.period()) {
                case "DAY" -> "按日";
                case "WEEK" -> "按周（周一起）";
                case "MONTH" -> "按月";
                default -> throw new ServiceException("统计粒度无效");
            };
            String object = query.objectType() == null ? null : switch (query.objectType()) {
                case "EQUIPMENT" -> "设备";
                case "FIXTURE" -> "检具";
                default -> query.objectType();
            };
            Row title = sheet.createRow(1);
            title.setHeightInPoints(25);
            for (int i = 1; i <= 6; i++) title.createCell(i).setCellStyle(heading);
            title.getCell(1).setCellValue(domain + "统计报表");
            line(sheet, 2, 1, SUMMARY, null, "生成时间", TimeUtil.now(), "业务时区", "香港时间");
            line(sheet, 4, 1, "业务域", domain, "快照时间", report.asOf(), "数据范围", scope);
            line(sheet, 5, 1, "开始日期（含）", query.startDate(), "结束日期（含）", query.endDate(), "趋势分组", period);
            line(sheet, 6, 1, "车间编号", query.workshopId() == null ? "全部授权车间" : query.workshopId().toString(),
                    "产线", query.line(), "机台", query.machine());
            line(sheet, 7, 1, "人员", query.employee(), "产品", query.product(), "工序", query.process());
            line(sheet, 8, 1, "维修对象", object, "故障类型", query.faultType(), "关键词", query.keyword());
            line(sheet, 9, 1, "导出主表行数", report.total(), "下钻条件", drillLabel(query, report),
                    "分组标识", query.groupKey());
            line(sheet, 10, 1, "统计范围", "按筛选条件汇总", "明细范围", "按下钻条件导出",
                    "空值说明", "未采集、不适用或无有效分母的值留空，零值保留。");
            int cursor = 12;
            headers(sheet, cursor++, 1, "指标", "统计值", "单位", "样本量", "指标标识", "口径说明");
            for (var metric : report.metrics()) {
                line(sheet, cursor++, 1, metric.label(), metric.value(), metric.unit(), metric.samples(),
                        metric.key(), metric.description());
            }
            int groupHeader = cursor + 1;
            headers(sheet, groupHeader, 1, "分组维度", "分组名称", "数量", "已完成", "分组标识", "说明");
            cursor = groupHeader + 1;
            for (var group : report.groups()) {
                if (group.entries().isEmpty()) line(sheet, cursor++, 1, group.title(), "暂无数据");
                for (var entry : group.entries()) {
                    line(sheet, cursor++, 1, group.title(), entry.label(), entry.count(), entry.completed(),
                            entry.key(), entry.detail());
                }
            }
            sheet.createFreezePane(2, 3);
            if (cursor > groupHeader + 1) sheet.setAutoFilter(new CellRangeAddress(groupHeader, cursor - 1, 1, 6));
        }

        private String drillLabel(ReportQuery query, ReportDTO report) {
            if (query.metric() != null) {
                return report.metrics().stream().filter(m -> m.key().equals(query.metric()))
                        .map(ReportDTO.Metric::label).findFirst().orElse(query.metric());
            }
            if (query.dimension() == null) return "全部明细";
            return report.groups().stream().filter(g -> g.dimension().equals(query.dimension()))
                    .map(g -> g.title() + " / " + g.entries().stream().filter(e -> e.key().equals(query.groupKey()))
                            .map(ReportDTO.Entry::label).findFirst().orElse(query.groupKey()))
                    .findFirst().orElse(query.dimension());
        }

        void detail(ReportSheet data) {
            Sheet sheet = book.getSheet(data.name());
            List<String> labels = data.headers();
            headers(sheet, 0, 0, labels.toArray(String[]::new));
            int[] widths = new int[labels.size()];
            for (int i = 0; i < widths.length; i++) {
                widths[i] = Math.min(56, Math.max(14, labels.get(i).length() * 2 + 5));
            }
            int row = 1;
            for (var values : data.rows()) {
                if (values.size() != labels.size()) throw new ServiceException(data.name() + "明细列数与表头不一致");
                Row target = sheet.createRow(row++);
                for (int i = 0; i < values.size(); i++) {
                    Object value = values.get(i);
                    if (value instanceof Number && labels.get(i).endsWith("编号")) value = value.toString();
                    put(target.createCell(i), value);
                    if (value != null && widths[i] < 56) {
                        String display = value.toString();
                        int size = value instanceof LocalDateTime ? 23 : display.length() >= 56 ? 56 :
                                display.codePoints().map(c -> c > 127 ? 2 : 1).sum() + 3;
                        widths[i] = Math.min(56, Math.max(widths[i], size));
                    }
                }
            }
            widths(sheet, widths);
            finishTable(sheet, row, labels.size());
        }

        private void finishTable(Sheet sheet, int rows, int columns) {
            sheet.setDisplayGridlines(false);
            sheet.createFreezePane(columns > 1 ? 1 : 0, 1);
            sheet.setAutoFilter(new CellRangeAddress(0, rows - 1, 0, columns - 1));
        }

        private void widths(Sheet sheet, int... sizes) {
            for (int i = 0; i < sizes.length; i++) sheet.setColumnWidth(i, sizes[i] * 256);
        }

        private void headers(Sheet sheet, int index, int first, String... labels) {
            Row row = line(sheet, index, first, (Object[]) labels);
            row.setHeightInPoints(22);
            row.forEach(cell -> cell.setCellStyle(header));
        }

        private Row line(Sheet sheet, int index, int first, Object... values) {
            checkRows(sheet.getSheetName(), index + 1L);
            Row row = sheet.createRow(index);
            for (int i = 0; i < values.length; i++) put(row.createCell(first + i), values[i]);
            return row;
        }

        /** 文本始终走字符串单元格。Excel 数值仅可靠保留 15 位有效数字，超限时保存原文。 */
        private void put(Cell cell, Object value) {
            if (value == null) return;
            if (value instanceof LocalDateTime time && time.getYear() >= 1900 && time.getYear() <= 9999) {
                cell.setCellStyle(dateTime);
                cell.setCellValue(time);
            } else if (value instanceof LocalDate day && day.getYear() >= 1900 && day.getYear() <= 9999) {
                cell.setCellStyle(date);
                cell.setCellValue(day);
            } else if (value instanceof Boolean flag) {
                cell.setCellValue(flag);
            } else if (value instanceof Number n) {
                BigDecimal decimal = new BigDecimal(n.toString());
                double numeric = decimal.doubleValue();
                if (decimal.precision() <= 15 && Double.isFinite(numeric)
                        && BigDecimal.valueOf(numeric).compareTo(decimal) == 0) {
                    cell.setCellStyle(number);
                    cell.setCellValue(numeric);
                } else {
                    literal(cell, decimal.toPlainString());
                }
            } else {
                literal(cell, value.toString());
            }
        }

        /** 长字段在原位置显示预览，另表按原单元格和片段顺序保存全文。切分时不拆开代理对。 */
        private void literal(Cell cell, String value) {
            cell.setCellStyle(text);
            int limit = EXCEL.getMaxTextLength();
            if (value.length() <= limit) {
                cell.setCellValue(value);
                return;
            }
            if (longText == null) {
                longText = book.createSheet(LONG_TEXT);
                widths(longText, 24, 18, 12, 75);
                headers(longText, 0, 0, "来源工作表", "原始单元格", "片段序号", "完整内容（按序拼接）");
            }
            int part = 1;
            for (int start = 0; start < value.length();) {
                int end = start + Math.min(limit, value.length() - start);
                if (end < value.length() && Character.isHighSurrogate(value.charAt(end - 1))) end--;
                line(longText, nextPart++, 0, cell.getSheet().getSheetName(), cell.getAddress().formatAsString(),
                        part++, value.substring(start, end));
                start = end;
            }
            int preview = value.offsetByCodePoints(0, 80);
            cell.setCellValue(value.substring(0, preview) + "…（全文见“" + LONG_TEXT + "”）");
        }

        void finishLongText() {
            if (longText == null) return;
            finishTable(longText, nextPart, 4);
        }
    }
}
