package com.scxd.gig.report.service;

import com.scxd.gig.report.dto.ReportSheet;
import com.scxd.gig.repair.service.RepairTimes;
import com.scxd.gig.report.service.ReportTable.Key;
import com.scxd.gig.util.JsonUtil;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 共用展示、原始字段和筛选口径。仅从业务快照提取姓名、工号，不输出完整账号资料。 */
final class ReportValues {
    private ReportValues() {}
    static final String MISSING = "未采集";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static boolean matches(String search, String... fields) {
        if (search == null) return true;
        String value = search.strip().toLowerCase(Locale.ROOT);
        return Arrays.stream(fields).anyMatch(field -> field != null && field.toLowerCase(Locale.ROOT).contains(value));
    }

    static String join(String... fields) {
        return String.join(" ", Arrays.stream(fields).filter(s -> s != null && !s.isBlank()).distinct().toList());
    }

    static String show(Object value) {
        if (value == null || value instanceof String s && s.isBlank()) return MISSING;
        return value instanceof LocalDateTime at ? DATE.format(at) : value.toString();
    }

    static String minutes(Number value) {
        return value == null ? MISSING : value + " 分钟";
    }

    static String person(Long id, String snapshot) {
        if (id == null) return MISSING;
        if (snapshot != null && !snapshot.isBlank()) {
            try {
                var json = JsonUtil.readTree(snapshot);
                String label = join(json.path("name").asText(""), json.path("employeeNo").asText(""));
                if (!label.isBlank()) return label;
            } catch (IOException ignored) {
                // 存量快照可能截断，不把原始 JSON 当作人员名称展示。
            }
        }
        return "人员 #" + id;
    }

    static Key employee(Long id, String label) {
        return new Key(id == null ? "-" : id.toString(), label);
    }

    static Key workshop(Long id, String label) {
        return new Key(id.toString(), label);
    }

    static boolean inverted(LocalDateTime start, LocalDateTime end) {
        return RepairTimes.inverted(start, end);
    }

    static Long duration(LocalDateTime start, LocalDateTime end) {
        return RepairTimes.duration(start, end);
    }

    /** 原始日期、数量和空值保留类型，防止报表空时间被误读成零值。 */
    static final class Sheet {
        private final String name;
        private final List<String> headers;
        private final List<List<Object>> rows = new ArrayList<>();

        Sheet(String name, String... headers) {
            this.name = name;
            this.headers = List.of(headers);
        }

        void add(Object... cells) {
            if (cells.length != headers.size()) throw new IllegalStateException(name + "列数与表头不一致");
            rows.add(Arrays.asList(cells));
        }

        ReportSheet build() {
            return new ReportSheet(name, headers, rows);
        }
    }
}
