package com.scxd.gig.report.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO;
import com.scxd.gig.report.dto.ReportDTO.*;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.dto.ReportSheet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * 每项统计同时登记其原单样本。下钻只替换明细集合，图表、分母和摘要始终取相同筛选下的全量数据。
 * 每个请求独立创建，保留原查询的业务时间倒序，最后才截取页面。
 */
final class ReportTable<T> {
    private final ReportQuery query;
    private final LocalDateTime asOf;
    private final List<Metric> metrics = new ArrayList<>();
    private final List<Group> groups = new ArrayList<>();
    private List<T> selected;
    private static final int PAGE_SIZE = 30;

    ReportTable(ReportQuery query, LocalDateTime asOf, List<T> all) {
        this.query = query;
        this.asOf = asOf;
        if ((query.metric() != null && query.dimension() != null)
                || (query.dimension() == null) != (query.groupKey() == null)) {
            throw new ServiceException("请选择一项指标或一项分组下钻");
        }
        if (query.metric() == null && query.dimension() == null) selected = all;
    }

    void metric(String key, String label, BigDecimal value, String unit, List<T> samples, String description) {
        metrics.add(new Metric(key, label, value, unit, (long) samples.size(), description));
        if (key.equals(query.metric())) selected = samples;
    }

    void count(String key, String label, List<T> rows, String description) {
        metric(key, label, BigDecimal.valueOf(rows.size()), "单", rows, description);
    }

    void sum(String key, String label, List<T> rows, ToLongFunction<T> value, String description) {
        metric(key, label, BigDecimal.valueOf(rows.stream().mapToLong(value).sum()), "次", rows, description);
    }

    void rate(String key, String label, List<T> denominator, Predicate<T> success, String description) {
        metric(key, label, divide(denominator.stream().filter(success).count() * 100, denominator.size()),
                "%", denominator, description);
    }

    void mean(String key, String label, List<T> rows, Function<T, Long> minutes, String description) {
        List<T> samples = rows.stream().filter(t -> minutes.apply(t) != null).toList();
        metric(key, label, average(samples, minutes), "分钟", samples, description);
    }

    static <T> BigDecimal average(List<T> rows, Function<T, Long> minutes) {
        LongSummaryStatistics stats = rows.stream().map(minutes).filter(Objects::nonNull)
                .mapToLong(Long::longValue).summaryStatistics();
        return divide(stats.getSum(), stats.getCount());
    }

    private static BigDecimal divide(long total, long count) {
        return count == 0 ? null : BigDecimal.valueOf(total).divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
    }

    record Key(String id, String label) {
        static Key text(String text) {
            return text == null || text.isBlank() ? new Key("-", "未采集") : new Key("v:" + text, text);
        }
    }

    Key period(LocalDateTime at) {
        var date = at.toLocalDate();
        String label = switch (query.period()) {
            case "DAY" -> date.toString();
            case "WEEK" -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
            case "MONTH" -> YearMonth.from(date).toString();
            default -> throw new ServiceException("未知的统计粒度");
        };
        return new Key(label, label);
    }

    void group(String dimension, String title, List<T> rows, Function<T, Key> key,
               Predicate<T> completed, Function<List<T>, String> detail) {
        many(dimension, title, rows, row -> List.of(key.apply(row)), completed,
                detail == null ? null : (k, entries) -> detail.apply(entries));
    }

    /** 一张单可以涉及多个物品、故障词或动作人。同一分组按单号只进入一次。 */
    void many(String dimension, String title, List<T> rows, Function<T, ? extends Collection<Key>> keys,
              Predicate<T> completed, BiFunction<Key, List<T>, String> detail) {
        Map<String, Key> labels = new HashMap<>();
        Map<String, List<T>> buckets = new LinkedHashMap<>();
        for (T row : rows) {
            for (Key key : keys.apply(row)) {
                labels.putIfAbsent(key.id(), key);
                List<T> bucket = buckets.computeIfAbsent(key.id(), k -> new ArrayList<>());
                if (bucket.isEmpty() || bucket.get(bucket.size() - 1) != row) bucket.add(row);
            }
        }
        List<Entry> entries = new ArrayList<>();
        buckets.forEach((id, items) -> {
            Key key = labels.get(id);
            entries.add(new Entry(id, key.label(), items.size(),
                    completed == null ? null : items.stream().filter(completed).count(),
                    detail == null ? null : detail.apply(key, items)));
        });
        entries.sort("PERIOD".equals(dimension) ? Comparator.comparing(Entry::key)
                : Comparator.comparingLong(Entry::count).reversed().thenComparing(Entry::label).thenComparing(Entry::key));
        groups.add(new Group(dimension, title, entries));
        if (dimension.equals(query.dimension())) selected = buckets.getOrDefault(query.groupKey(), List.of());
    }

    ReportResult result(Function<T, Row> row, boolean export, Function<List<T>, List<ReportSheet>> sheets) {
        if (selected == null) throw new ServiceException("未知的统计指标或分组");
        int page = query.page() == null ? 1 : query.page();
        if (page < 1) throw new ServiceException("页码须从 1 开始");
        List<Row> rows = selected.stream().skip((page - 1L) * PAGE_SIZE).limit(PAGE_SIZE).map(row).toList();
        ReportDTO dto = new ReportDTO(query.domain(), asOf, metrics, groups, selected.size(), page, rows);
        return new ReportResult(dto, export ? sheets.apply(selected) : List.of());
    }
}
