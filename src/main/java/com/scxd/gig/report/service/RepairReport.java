package com.scxd.gig.report.service;

import com.scxd.gig.repair.entity.*;
import com.scxd.gig.repair.enums.RepairObjectType;
import com.scxd.gig.repair.service.RepairTimes;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO.Row;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.repository.ReportRepository;
import com.scxd.gig.report.service.ReportTable.Key;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.scxd.gig.repair.enums.RepairOrderStatus.*;
import static com.scxd.gig.report.service.ReportValues.*;

/** 报修主单维度的质量、时效与故障分析。人员归属取当前主修，操作量另按实际动作人归集。 */
record RepairReport(ReportRepository repository, Map<Long, String> shops) {
    private static final Pattern WORDS = Pattern.compile("[\\p{P}\\p{Z}\\s]+");

    ReportResult analyze(ReportQuery q, LocalDateTime asOf, boolean export) {
        Map<Long, String> names = shops.isEmpty() ? Map.of() : repository.workers(shops.keySet());
        List<Sample> all = load(q, asOf, names);
        var table = new ReportTable<>(q, asOf, all);
        List<Sample> valid = all.stream().filter(s -> s.o.getStatus() != VOIDED).toList();
        List<Sample> success = valid.stream().filter(Sample::success).toList();
        List<Sample> active = valid.stream().filter(s -> !s.success()).toList();
        List<Sample> rework = valid.stream().filter(Sample::reworked).toList();
        List<Sample> due = success.stream().filter(s -> s.o.getExpectedAt() != null && s.times.cycle() != null).toList();
        table.count("TOTAL", "有效报修", valid, "按报修派工日归属，排除已作废单，每个维修单号只计一次");
        table.count("COMPLETED", "维修成功", success, "有效报修中当前已确认成功的维修单");
        table.count("ACTIVE", "在办", active, "有效报修减去维修成功，含待验收及待交接");
        table.count("REWORK_ORDERS", "返工单数", rework, "至少发生一次主任退回的有效维修单");
        table.sum("REWORK_COUNT", "返工次数", rework, s -> s.o.getReworkCount(), "主任退回次数，不含误确认纠错");
        table.sum("CORRECTIONS", "纠错次数", valid.stream().filter(s -> s.o.getCorrectionCount() > 0).toList(),
                s -> s.o.getCorrectionCount(), "保留原结论的误确认纠错次数");
        table.rate("ON_TIME_RATE", "按期修复率", due, s -> !s.o.getDoneAt().isAfter(s.o.getExpectedAt()),
                "在期望时间内确认成功 ÷ 有期望时间及有效确认时间的成功单");
        table.rate("FIRST_FIX_RATE", "一次修复成功率", success, Sample::firstFix,
                "首轮直接成功且无返工、纠错的单数 ÷ 全部成功单");
        table.count("OVERDUE", "逾期未完", active.stream().filter(s -> s.o.getExpectedAt() != null
                && s.o.getExpectedAt().isBefore(asOf)).toList(), "查询时已超过期望修复时间的在办单");
        table.mean("RESPONSE_AVG", "平均响应", valid, s -> s.times.response(), "首轮接单至首次到岗，起止成对且未倒置，含在办单");
        table.mean("WORK_AVG", "平均维修工时", valid, Sample::workSample,
                "有效单按已完轮逐轮取整分钟后求和，合计大于零才计入。含待料及在办单已完轮，不含当前未完轮");
        table.mean("CYCLE_AVG", "平均修复周期", success, s -> s.times.cycle(), "报修派工至最终确认成功，仅统计有效起止时间");
        table.mean("WAIT_AVG", "平均已结束待料", valid, Sample::waitSample,
                "按单合并已结束待料区间，合计大于零分钟才计入，未结束段不计");
        totalMinutes(table, "WORK_ONGOING", "当前轮已历时", active, s -> s.times.ongoing(), "在办单当前轮到岗至查询时的暂估合计，不计入已完平均");
        totalMinutes(table, "WAIT_OPEN", "未结束待料暂估", active, s -> s.times.openWait(), "按单合并至查询时刻的待料区间，扣除已结束段的重叠部分");
        List<Sample> down = valid.stream().filter(s -> !s.times.downtime().isEmpty()).toList();
        table.metric("DOWNTIME", "停机时长", downtime(down, false), "分钟", down,
                "独立停机起止完整的工单，按同一设备或检具合并跨单重叠区间后求和");
        table.metric("WAIT_DOWNTIME", "待料导致停机", downtime(down, true), "分钟", down,
                "已结束待料与本单独立停机区间取交集，再按同一对象跨单合并，未采集停机不计");
        table.count("MISSING_DOWNTIME", "停机未采集", valid.stream().filter(s -> s.times.downtime().isEmpty()).toList(),
                "缺少独立停机起止或记录倒置，不能用维修周期替代");
        table.count("ANOMALY", "时间异常", valid.stream().filter(s -> s.times.anomaly() != null).toList(),
                "时间倒置或已完成记录缺少必要起止时间，对应无效时长不计平均");
        table.count("MISSING", "成功单计时缺失", success.stream().filter(Sample::missing).toList(),
                "成功单缺少接单、首轮到岗、任一轮工时起止或确认成功时间，包含在时间异常中");
        table.count("VOIDED", "作废", all.stream().filter(s -> s.o.getStatus() == VOIDED).toList(), "按报修日期单列，保留原因及关联原单");
        table.count("RELATED", "关联报修", valid.stream().filter(s -> s.o.getRelatedRepairNo() != null).toList(),
                "明确关联原单的有效报修，和同机台本期重复频次分开核对");
        groups(table, valid, names);
        return table.result(Sample::row, export, selected -> RepairSheets.build(selected, names));
    }

    private void totalMinutes(ReportTable<Sample> table, String key, String label, List<Sample> rows,
                              java.util.function.Function<Sample, Long> value, String description) {
        List<Sample> samples = rows.stream().filter(s -> value.apply(s) != null).toList();
        table.metric(key, label, samples.isEmpty() ? null : BigDecimal.valueOf(samples.stream().mapToLong(value::apply).sum()),
                "分钟", samples, description);
    }

    private void groups(ReportTable<Sample> table, List<Sample> valid, Map<Long, String> names) {
        table.group("PERIOD", "报修趋势", valid, s -> table.period(s.o.getDispatchedAt()), Sample::success, RepairReport::performance);
        table.group("EMPLOYEE", "当前主修", valid, s -> employee(s.o.getAssigneeId(), s.employee), Sample::success, RepairReport::performance);
        table.many("ACCEPTOR", "实际接单人（主修，按单去重）", valid,
                s -> s.receipts().stream().map(a -> employee(a.getEmployeeId(), worker(names, a.getEmployeeId()))).toList(),
                null, (key, list) -> "本人接单 " + list.stream().flatMap(s -> s.receipts().stream())
                        .filter(a -> key.id().equals(a.getEmployeeId().toString())).count() + " 次");
        table.many("CONFIRMER", "实际验收人（按单去重）", valid,
                s -> s.rounds.stream().filter(r -> r.getConfirmBy() != null)
                        .map(r -> employee(r.getConfirmBy(), person(r.getConfirmBy(), r.getConfirmSnapshot()))).toList(),
                null, (key, list) -> "验收 " + list.stream().flatMap(s -> s.rounds.stream())
                        .filter(r -> key.id().equals(String.valueOf(r.getConfirmBy()))).count() + " 次");
        table.group("STATUS", "在册状态（不含作废）", valid, s -> Key.text(s.status()), null, null);
        table.group("WORKSHOP", "车间", valid, s -> workshop(s.o.getWorkshopId(), s.shop), Sample::success, RepairReport::performance);
        table.group("OBJECT_TYPE", "报修对象", valid, s -> Key.text(s.type()), Sample::success, null);
        List<Sample> machines = valid.stream().filter(s -> s.o.getObjectType() == RepairObjectType.EQUIPMENT
                && (s.o.getMachineId() != null || s.o.getMachineCode() != null && !s.o.getMachineCode().isBlank())).toList();
        // 主表按报修时间、主键倒序返回。反向遍历，排除本期每台设备的第一单。
        Set<String> seen = new HashSet<>();
        List<Sample> repeated = new ArrayList<>();
        for (int i = machines.size() - 1; i >= 0; i--) {
            Sample s = machines.get(i);
            if (!seen.add(s.assetKey())) repeated.add(s);
        }
        Collections.reverse(repeated);
        table.count("REPEAT", "机台重复报修", repeated,
                "同一机台本期首次有效报修以后的单数，不推断是否同一故障复发");
        table.group("MACHINE", "机台报修频次（本期首次后计重复）", machines,
                s -> new Key(s.assetKey(), join(s.o.getMachineCode(), s.o.getMachineName(), s.o.getObjectName())),
                Sample::success, list -> "重复 " + (list.size() - 1) + " 次，停机 " + minutes(downtime(list, false))
                        + "，待料停机 " + minutes(downtime(list, true)));
        table.group("FAULT_TYPE", "故障分类", valid, s -> Key.text(s.o.getFaultType()), Sample::success, null);
        table.many("FAULT_WORD", "故障描述词频（按标点和空白分词，同单去重）", valid,
                s -> WORDS.splitAsStream(s.o.getFaultDescription()).filter(word -> !word.isBlank())
                        .map(RepairReport::word).toList(), null, null);
    }

    /** 长描述无标点时仍保留原词；下钻键长度受接口限制。 */
    private static Key word(String word) {
        String text = word.toLowerCase(Locale.ROOT);
        if (text.length() <= 498) return Key.text(text);
        return new Key(UUID.nameUUIDFromBytes(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString(), text);
    }

    private static String performance(List<Sample> rows) {
        List<Sample> completed = rows.stream().filter(Sample::success).toList();
        return "平均响应 " + minutes(ReportTable.average(rows, s -> s.times.response()))
                + "，平均已完工时 " + minutes(ReportTable.average(rows, Sample::workSample))
                + "，返工 " + rows.stream().filter(Sample::reworked).count() + " 单，一次修复 "
                + completed.stream().filter(Sample::firstFix).count() + " 单";
    }

    private static BigDecimal downtime(List<Sample> rows, boolean waiting) {
        Map<String, List<RepairTimes.Span>> byAsset = new HashMap<>();
        for (Sample s : rows) {
            if (s.times.downtime().isEmpty()) continue;
            byAsset.computeIfAbsent(s.assetKey(), k -> new ArrayList<>())
                    .addAll(waiting ? s.times.waitingDown() : s.times.downtime());
        }
        return byAsset.isEmpty() ? null : BigDecimal.valueOf(byAsset.values().stream().mapToLong(RepairTimes::minutesOf).sum());
    }

    private List<Sample> load(ReportQuery q, LocalDateTime asOf, Map<Long, String> names) {
        if (shops.isEmpty()) return List.of();
        List<RepairOrder> orders = repository.repairs(q, shops.keySet()).stream()
                .filter(o -> q.objectType() == null || q.objectType().equals(o.getObjectType().name()))
                .filter(o -> matches(q.machine(), o.getMachineCode(), o.getMachineName(), o.getObjectName(), o.getObjectCode(), o.getStation()))
                .filter(o -> matches(q.faultType(), o.getFaultType()))
                .filter(o -> matches(q.keyword(), o.getRepairNo(), o.getRelatedRepairNo(), o.getFaultDescription(), o.getFaultType(),
                        o.getObjectName(), o.getObjectCode(), o.getRemark()))
                .toList();
        List<String> numbers = orders.stream().map(RepairOrder::getRepairNo).toList();
        var rounds = repository.rounds(numbers);
        var waits = repository.waits(numbers);
        var assignments = repository.assignments(numbers);
        List<Sample> rows = new ArrayList<>();
        for (RepairOrder o : orders) {
            String name = person(o.getAssigneeId(), o.getAssigneeSnapshot());
            // 改派生成的历史快照可能未保存工号，只在授权车间内补查搜索条件。
            if (!matches(q.employee(), name, o.getAssigneeId() == null ? null : names.get(o.getAssigneeId()))) continue;
            String no = o.getRepairNo();
            var history = rounds.getOrDefault(no, List.of());
            var waiting = waits.getOrDefault(no, List.of());
            rows.add(new Sample(o, shops.get(o.getWorkshopId()), name, history, waiting,
                    assignments.getOrDefault(no, List.of()), RepairTimes.of(o, history, waiting, asOf)));
        }
        return rows;
    }

    static String worker(Map<Long, String> names, Long id) {
        return names.getOrDefault(id, "人员 #" + id);
    }

    record Sample(RepairOrder o, String shop, String employee, List<RepairRound> rounds, List<RepairWaitRecord> waits,
                  List<RepairAssignment> assignments, RepairTimes times) {
        // 只在取平均样本时排除零分钟，详情和全量导出仍保留真实计时。
        private static Long positive(Long minutes) { return minutes != null && minutes > 0 ? minutes : null; }
        Long workSample() { return positive(times.work()); }
        Long waitSample() { return positive(times.waitMinutes()); }
        boolean success() { return o.getStatus() == SUCCESS; }
        boolean reworked() { return o.getReworkCount() > 0; }
        boolean firstFix() { return success() && o.getCurrentRoundNo() == 1 && !reworked() && o.getCorrectionCount() == 0; }
        boolean missing() {
            return o.getAcceptedAt() == null || times.firstArrival() == null || o.getDoneAt() == null
                    || rounds.stream().filter(r -> r.getRoundNo() >= 1 && r.getRoundNo() <= o.getCurrentRoundNo())
                    .filter(r -> r.getStartedAt() != null && r.getFinishedAt() != null)
                    .map(RepairRound::getRoundNo).distinct().count() != o.getCurrentRoundNo();
        }
        String type() { return o.getObjectType() == RepairObjectType.EQUIPMENT ? "设备" : "检具"; }
        String assetKey() {
            boolean machine = o.getObjectType() == RepairObjectType.EQUIPMENT;
            Long id = machine ? o.getMachineId() : o.getFixtureAssetId();
            String code = machine ? o.getMachineCode() : o.getObjectCode();
            String key = id != null ? "id:" + id : code != null && !code.isBlank() ? "code:" + code : "no:" + o.getRepairNo();
            return o.getWorkshopId() + "/" + o.getObjectType() + "/" + key;
        }
        List<RepairAssignment> receipts() {
            return assignments.stream().filter(a -> !a.isHelper() && "ACCEPTED".equals(a.getReceiptStatus())
                    && a.getRespondedAt() != null).toList();
        }
        String status() {
            return switch (o.getStatus()) {
                case WAIT_ACCEPT -> "待接单";
                case ACCEPTED -> "已接单";
                case WAIT_COORDINATION -> "待协调";
                case WAIT_HANDOVER -> "待交接";
                case REPAIRING -> "维修中";
                case PURCHASING -> "采购中";
                case WAIT_CONFIRM -> "待验收";
                case REWORKING -> "返工中";
                case SUCCESS -> "维修成功";
                case VOIDED -> "已作废";
            };
        }
        Row row() {
            String detail = "接单 " + show(o.getAcceptedAt()) + " · 首轮到岗 " + show(times.firstArrival())
                    + "\n成功确认 " + show(o.getDoneAt()) + " · 期望 " + show(o.getExpectedAt())
                    + "\n响应 " + minutes(times.response()) + " · 已完工时 " + minutes(times.work())
                    + " · 周期 " + minutes(times.cycle()) + " · 返工 " + o.getReworkCount() + " 次"
                    + "\n待料 " + minutes(times.waitMinutes()) + " · 停机 " + minutes(times.downMinutes())
                    + " · 待料停机 " + minutes(times.waitDownMinutes());
            if (o.getDowntimeStart() != null || o.getDowntimeEnd() != null) {
                detail += "\n停机区间 " + show(o.getDowntimeStart()) + " 至 " + show(o.getDowntimeEnd());
            }
            if (times.ongoing() != null) detail += " · 本轮已历时 " + minutes(times.ongoing());
            if (times.openWait() != null) detail += " · 未结束待料暂估 " + minutes(times.openWait());
            if (o.getRelatedRepairNo() != null) detail += " · 关联原单 " + o.getRelatedRepairNo();
            if (o.getStatus() == VOIDED) detail += " · 作废原因 " + show(o.getVoidReason());
            return new Row(o.getRepairNo(), shop, join(o.getMachineCode(), o.getObjectCode(), o.getObjectName(),
                    o.getStation(), o.getFaultType(), o.getFaultDescription()), employee, status(), o.getDispatchedAt(), detail, times.anomaly());
        }
    }
}
