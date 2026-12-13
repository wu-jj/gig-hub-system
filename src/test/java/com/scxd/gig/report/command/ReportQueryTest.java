package com.scxd.gig.report.command;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.util.JsonUtil;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/** 统计和导出共用的请求边界。单字段由 Bean Validation 检查，跨字段约束由命令检查。 */
class ReportQueryTest {
    private static final LocalDate START = LocalDate.of(2024, 1, 1);

    @Test
    @DisplayName("起止日均包含，允许单日、完整闰年、跨年 366 天，拒绝倒置和 367 天")
    void inclusiveCalendarDays() {
        assertThatCode(() -> dates(START, START).checkRange()).doesNotThrowAnyException();
        assertThatCode(() -> dates(START, LocalDate.of(2024, 12, 31)).checkRange()).doesNotThrowAnyException();
        var yearEnd = LocalDate.of(2025, 12, 31);
        assertThatCode(() -> dates(yearEnd, yearEnd.plusDays(365)).checkRange()).doesNotThrowAnyException();
        assertThatThrownBy(() -> dates(START, START.minusDays(1)).checkRange()).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> dates(START, START.plusDays(366)).checkRange()).isInstanceOf(ServiceException.class);
    }

    @Test
    @DisplayName("允许最早业务日和上界可安全加一天的日期，拒绝越界年份")
    void supportedYears() {
        LocalDate first = LocalDate.of(1000, 1, 1);
        LocalDate last = LocalDate.of(9998, 12, 31);
        assertThatCode(() -> dates(first, first).checkRange()).doesNotThrowAnyException();
        assertThatCode(() -> dates(last, last).checkRange()).doesNotThrowAnyException();
        assertThatThrownBy(() -> dates(first.minusDays(1), first).checkRange()).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> dates(last, last.plusDays(1)).checkRange()).isInstanceOf(ServiceException.class);
    }

    @Test
    @DisplayName("一次只能传一个指标或一组完整的分组键，不能同时下钻")
    void drillBoundaries() {
        assertThatCode(() -> drill("TOTAL", null, null).checkRange()).doesNotThrowAnyException();
        assertThatCode(() -> drill(null, "STATUS", "已完成").checkRange()).doesNotThrowAnyException();
        assertThatCode(() -> drill(" ", " ", " ").checkRange()).doesNotThrowAnyException();
        for (ReportQuery invalid : List.of(drill(null, "STATUS", null), drill(null, " ", "1"),
                drill(null, "STATUS", "  "), drill("TOTAL", "STATUS", "未完成"))) {
            assertThatThrownBy(invalid::checkRange).isInstanceOf(ServiceException.class);
        }
    }

    @Test
    @DisplayName("空白筛选统一为空，默认第一页，非空分组键保持原值以避免回传后错组")
    void normalization() {
        var q = new ReportQuery("REPAIR", START, START, "DAY", null, "  ", "  机台 一  ", " 张三 ",
                "\t", " 工序 ", " 故障 ", " EQUIPMENT ", "   ", " ", "  FAULT_TYPE ", "v: 原始键 ", null);
        assertThat(q.line()).isNull();
        assertThat(q.product()).isNull();
        assertThat(q.keyword()).isNull();
        assertThat(q.metric()).isNull();
        assertThat(q.machine()).isEqualTo("机台 一");
        assertThat(q.employee()).isEqualTo("张三");
        assertThat(q.process()).isEqualTo("工序");
        assertThat(q.faultType()).isEqualTo("故障");
        assertThat(q.objectType()).isEqualTo("EQUIPMENT");
        assertThat(q.dimension()).isEqualTo("FAULT_TYPE");
        assertThat(q.groupKey()).isEqualTo("v: 原始键 ");
        assertThat(q.page()).isEqualTo(1);
    }

    @Test
    @DisplayName("必填项、业务域、时间粒度、车间、对象类型、页码和文本长度逐项核对")
    void validatesFields() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var type = ReportQuery.class;
            assertThat(validator.validate(dates(START, START))).isEmpty();
            for (String field : List.of("domain", "period", "startDate", "endDate")) {
                assertThat(validator.validateValue(type, field, null)).as(field).isNotEmpty();
            }
            for (String domain : List.of("DEBUG", "REPAIR", "PURCHASE")) {
                assertThat(validator.validateValue(type, "domain", domain)).isEmpty();
            }
            for (String period : List.of("DAY", "WEEK", "MONTH")) {
                assertThat(validator.validateValue(type, "period", period)).isEmpty();
            }
            assertThat(validator.validateValue(type, "domain", "UNKNOWN")).isNotEmpty();
            assertThat(validator.validateValue(type, "period", "YEAR")).isNotEmpty();
            assertThat(validator.validateValue(type, "objectType", "FIXTURE")).isEmpty();
            assertThat(validator.validateValue(type, "objectType", "OTHER")).isNotEmpty();
            assertThat(validator.validateValue(type, "workshopId", 0L)).isNotEmpty();
            assertThat(validator.validateValue(type, "page", 0)).isNotEmpty();
            assertThat(validator.validateValue(type, "page", 1_000_000)).isEmpty();
            assertThat(validator.validateValue(type, "page", 1_000_001)).isNotEmpty();
            for (String field : List.of("line", "machine", "employee", "product", "process", "faultType",
                    "keyword", "metric", "dimension", "groupKey")) {
                int limit = "groupKey".equals(field) ? 500 : 100;
                assertThat(validator.validateValue(type, field, "甲".repeat(limit))).as(field).isEmpty();
                assertThat(validator.validateValue(type, field, "甲".repeat(limit + 1))).as(field).isNotEmpty();
            }
        }
    }

    @Test
    @DisplayName("小数车间编号不得截断后变成另一个合法车间")
    void workshopIsExact() {
        assertThatThrownBy(() -> JsonUtil.SERIALIZER.readValue("{\"workshopId\":5.9}", ReportQuery.class))
                .hasRootCauseInstanceOf(ArithmeticException.class);
    }

    @Test
    @DisplayName("明细页码不接受小数，默认第一页不受影响")
    void pageIsExact() throws Exception {
        assertThatThrownBy(() -> JsonUtil.readType("{\"page\":1.9}", ReportQuery.class))
                .hasRootCauseInstanceOf(ArithmeticException.class);
        assertThat(JsonUtil.readType("{}", ReportQuery.class).page()).isOne();
    }

    private ReportQuery dates(LocalDate from, LocalDate to) {
        return new ReportQuery("DEBUG", from, to, "MONTH", null, null, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    private ReportQuery drill(String metric, String dimension, String key) {
        return new ReportQuery("DEBUG", START, START, "DAY", 5L, null, null, null, null, null,
                null, null, null, metric, dimension, key, 1);
    }
}
