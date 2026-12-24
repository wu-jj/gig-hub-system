package com.scxd.gig.report.service;

import com.scxd.gig.debug.entity.*;
import com.scxd.gig.debug.enums.AssignType;
import com.scxd.gig.debug.enums.InspectionResult;
import com.scxd.gig.debug.enums.PreparationStatus;
import com.scxd.gig.organization.entity.ProductionLine;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO.Row;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.dto.ReportSheet;
import com.scxd.gig.report.repository.ReportRepository;
import com.scxd.gig.report.service.ReportTable.Key;

import java.time.LocalDateTime;
import java.util.*;

import static com.scxd.gig.debug.enums.DebugOrderStatus.*;
import static com.scxd.gig.report.service.ReportValues.*;

/** 首派时间和首派人员决定调试归属。准备不足重派、返工、纠错不增加派单总量。 */
record DebugReport(ReportRepository repository, Map<Long, String> shops) {

    ReportResult analyze(ReportQuery q, LocalDateTime asOf, boolean export) {
        List<Sample> all = load(q);
        var table = new ReportTable<>(q, asOf, all);
        List<Sample> valid = all.stream().filter(s -> s.dispatched() && !s.voided()).toList();
        List<Sample> rework = valid.stream().filter(s -> s.order.getReworkCount() > 0).toList();
        List<Sample> feedback = valid.stream().filter(s -> !s.feedback.isEmpty()).toList();
        table.count("TOTAL", "有效派单", valid, "按首次派发日期和首派调试员归属，排除作废，重派和返工不增单");
        table.count("COMPLETED", "合格完成", valid.stream().filter(Sample::completed).toList(), "有效派单中当前已合格的单数");
        table.count("ACTIVE", "未完成", valid.stream().filter(s -> !s.completed()).toList(), "含派后反馈回到待准备的调试单");
        table.rate("COMPLETION_RATE", "完成率", valid, Sample::completed, "合格完成 ÷ 有效派单，下钻为全部有效派单");
        table.count("REWORK_ORDERS", "返工单数", rework, "有效派单中至少一次检验不合格返工");
        table.sum("REWORK_COUNT", "返工次数", rework, s -> s.order.getReworkCount(), "各单有效不合格引起的追加执行次数，不含准备反馈");
        table.sum("CORRECTIONS", "纠错次数", valid.stream().filter(s -> s.order.getCorrectionCount() > 0).toList(),
                s -> s.order.getCorrectionCount(), "误判纠错次数单独列示");
        table.count("FEEDBACK_ORDERS", "准备异常单数", feedback, "发生现场准备不足反馈的有效派单，按单号去重");
        table.sum("FEEDBACK_COUNT", "准备反馈次数", feedback, s -> s.feedback.size(), "同单多次反馈逐次累计");
        table.count("PREPARING", "派前待准备", all.stream().filter(s -> !s.dispatched() && s.order.getStatus() == PENDING_PREP).toList(),
                "尚未派发，按创建日单列");
        table.count("VOIDED", "派后作废", all.stream().filter(s -> s.dispatched() && s.voided()).toList(), "按首次派发日期单列");
        table.count("PRE_DISPATCH_VOIDED", "派前作废", all.stream().filter(s -> !s.dispatched() && s.voided()).toList(),
                "按创建日期单列，不计入有效派单");
        table.count("ANOMALY", "数据异常", all.stream().filter(s -> s.anomaly() != null).toList(), "首派信息缺失或时间倒置，含作废单");
        table.group("PERIOD", "首派趋势", valid, s -> table.period(s.date()), Sample::completed, DebugReport::detail);
        table.group("PREP_PERIOD", "派前待准备趋势（按创建日）",
                all.stream().filter(s -> !s.dispatched() && s.order.getStatus() == PENDING_PREP).toList(),
                s -> table.period(s.date()), null, null);
        table.group("VOID_PERIOD", "作废趋势（未派按创建日）", all.stream().filter(Sample::voided).toList(),
                s -> table.period(s.date()), null, list -> "派前作废 " + list.stream().filter(s -> !s.dispatched()).count() + " 单");
        table.group("EMPLOYEE", "首派调试员", valid, s -> employee(s.firstId, s.first), Sample::completed, DebugReport::detail);
        table.group("EMPLOYEE_PERIOD", "首派调试员分期统计", valid, s -> {
            Key period = table.period(s.date());
            return new Key(period.id() + "/" + s.firstId, period.label() + " · " + s.first);
        }, Sample::completed, DebugReport::detail);
        table.group("STATUS", "有效派单当前状态", valid, s -> Key.text(s.status()), null, null);
        table.group("WORKSHOP", "车间", valid, s -> workshop(s.order.getWorkshopId(), s.shop), Sample::completed, null);
        table.group("LINE", "产线", valid, s -> new Key(String.valueOf(s.order.getLineId()), s.line), Sample::completed, null);
        table.group("MACHINE", "机台", valid, s -> new Key(s.order.getMachineId().toString(), s.machine()), Sample::completed, null);
        table.group("PRODUCT", "产品", valid, s -> Key.text(s.order.getProductModel()), Sample::completed, null);
        table.group("PROCESS", "工序", valid, s -> Key.text(s.order.getProcessName()), Sample::completed, null);
        return table.result(Sample::row, export, this::sheets);
    }

    private static String detail(List<Sample> rows) {
        return "未完成 " + rows.stream().filter(s -> !s.completed()).count() + " 单，返工 "
                + rows.stream().filter(s -> s.order.getReworkCount() > 0).count() + " 单，反馈 "
                + rows.stream().mapToInt(s -> s.feedback.size()).sum() + " 次";
    }

    private List<Sample> load(ReportQuery q) {
        if (shops.isEmpty()) return List.of();
        Map<Long, ProductionLine> lines = repository.lines(shops.keySet());
        List<DebugOrder> orders = repository.debug(q, shops.keySet()).stream()
                .filter(o -> matches(q.machine(), o.getMachineName(), o.getMachineCode()))
                .filter(o -> matches(q.product(), o.getProductModel()) && matches(q.process(), o.getProcessName()))
                .filter(o -> matches(q.keyword(), o.getOrderNo(), o.getMachineCode(), o.getMachineName(),
                        o.getProductModel(), o.getProcessName(), o.getProgramDescription(), o.getRemark()))
                .toList();
        List<String> numbers = orders.stream().map(DebugOrder::getOrderNo).toList();
        var dispatches = repository.dispatches(numbers);
        var feedbacks = repository.feedbacks(numbers);
        List<Sample> rows = new ArrayList<>();
        for (DebugOrder o : orders) {
            ProductionLine line = o.getLineId() == null ? null : lines.get(o.getLineId());
            String lineName = line != null && o.getWorkshopId().equals(line.getWorkshopId())
                    ? join(line.getCode(), line.getName()) : MISSING;
            if (!matches(q.line(), lineName)) continue;
            var history = dispatches.getOrDefault(o.getOrderNo(), List.of());
            DebugDispatch first = history.stream().filter(d -> d.getDispatchNo() == 1).findFirst().orElse(null);
            String name = first == null ? MISSING : person(first.getAssigneeId(), first.getAssigneeSnapshot());
            if (!matches(q.employee(), name)) continue;
            rows.add(new Sample(o, shops.get(o.getWorkshopId()), lineName, first == null ? null : first.getAssigneeId(),
                    name, history, feedbacks.getOrDefault(o.getOrderNo(), List.of())));
        }
        return rows;
    }

    private record Sample(DebugOrder order, String shop, String line, Long firstId, String first,
                          List<DebugDispatch> dispatches, List<DebugFeedback> feedback) {
        boolean dispatched() { return order.getFirstDispatchedAt() != null; }
        boolean voided() { return order.getStatus() == VOIDED; }
        boolean completed() { return order.getStatus() == QUALIFIED; }
        LocalDateTime date() { return dispatched() ? order.getFirstDispatchedAt() : order.getCreatedTime(); }
        String machine() { return join(order.getMachineCode(), order.getMachineName()); }
        String current() { return person(order.getCurrentAssigneeId(), order.getAssigneeSnapshot()); }
        String status() {
            return switch (order.getStatus()) {
                case PENDING_PREP -> dispatched() ? "派后待准备" : "派前待准备";
                case WAIT_ACCEPT -> "待接单";
                case DEBUGGING -> "调试中";
                case WAIT_INSPECT -> "待检验";
                case REWORKING -> "返工中";
                case QUALIFIED -> "合格完成";
                case VOIDED -> "已作废";
            };
        }

        String anomaly() {
            if (dispatched() && firstId == null) return "未采集首派人员";
            if (inverted(order.getFirstDispatchedAt(), order.getLatestDispatchedAt())
                    || inverted(order.getLatestDispatchedAt(), order.getCompletedAt())
                    || dispatches.stream().anyMatch(d -> inverted(d.getDispatchedAt(), d.getAcceptedAt()))) return "派单、接单或完成时间倒置";
            return null;
        }

        Row row() {
            return new Row(order.getOrderNo(), shop, join(machine(), order.getProductModel(), order.getProcessName()),
                    first, status(), date(), line + " · 当前人员 " + current() + " · " + dispatches.size()
                    + " 次派发，最近 " + show(order.getLatestDispatchedAt()) + " · 返工 " + order.getReworkCount()
                    + " 次，反馈 " + feedback.size() + " 次 · 完成 " + show(order.getCompletedAt())
                    + (voided() ? " · 作废原因 " + show(order.getVoidReason()) : ""), anomaly());
        }
    }

    private List<ReportSheet> sheets(List<Sample> rows) {
        Sheet main = new Sheet("调试单", "调试单号", "车间", "产线", "机台编号", "机台名称", "产品型号", "工序", "程序说明",
                "准备状态", "创建时间", "首次派发", "最近派发", "首派调试员", "当前调试员", "状态", "完成时间", "派次",
                "返工次数", "纠错次数", "反馈次数", "作废人编号", "作废时间", "作废原因", "数据异常");
        Sheet dispatches = new Sheet("调试派发", "调试单号", "派次", "派发方式", "派发人", "派发时间", "调试员", "接单人编号", "接单时间");
        Sheet feedback = new Sheet("准备反馈", "调试单号", "反馈号", "派次", "轮次", "缺项", "描述", "反馈人", "反馈时间",
                "是否处理", "处理人编号", "处理时间", "处理说明", "重派批次");
        Sheet inspections = new Sheet("调试检验", "调试单号", "轮次", "派次", "调试说明", "送检人", "送检时间", "领取人",
                "领取时间", "检验人", "检验时间", "检验结论", "备注", "纠错原因");
        Sheet defects = new Sheet("检验尺寸", "调试单号", "轮次", "序号", "尺寸名称", "标准", "实测");
        List<String> numbers = rows.stream().map(s -> s.order.getOrderNo()).toList();
        var rounds = numbers.isEmpty() ? Map.<String, List<DebugRound>>of() : repository.inspections(numbers);
        var sizes = numbers.isEmpty() ? Map.<String, List<DebugDefect>>of() : repository.defects(numbers);
        for (Sample s : rows) {
            DebugOrder o = s.order;
            String no = o.getOrderNo();
            main.add(no, s.shop, s.line, o.getMachineCode(), o.getMachineName(), o.getProductModel(), o.getProcessName(),
                    o.getProgramDescription(), o.getPreparationStatus() == PreparationStatus.COMPLETED ? "已完成" : "未完成",
                    o.getCreatedTime(), o.getFirstDispatchedAt(), o.getLatestDispatchedAt(), s.first, s.current(), s.status(),
                    o.getCompletedAt(), s.dispatches.size(), o.getReworkCount(), o.getCorrectionCount(), s.feedback.size(),
                    o.getVoidBy(), o.getVoidAt(), o.getVoidReason(), s.anomaly());
            for (DebugDispatch d : s.dispatches) {
                String method = d.getAssignType() == null ? MISSING : d.getAssignType() == AssignType.DESIGNATED ? "指定" : "随机";
                dispatches.add(no, d.getDispatchNo(), method, person(d.getDispatchedBy(), d.getDispatchedSnapshot()),
                        d.getDispatchedAt(), person(d.getAssigneeId(), d.getAssigneeSnapshot()), d.getAcceptedBy(), d.getAcceptedAt());
            }
            for (DebugFeedback f : s.feedback) {
                feedback.add(no, f.getFeedbackNo(), f.getDispatchNo(), f.getRoundNo(), f.getItems(), f.getDescription(),
                        person(f.getFeedbackBy(), f.getFeedbackSnapshot()), f.getFeedbackAt(), Boolean.TRUE.equals(f.getHandled()) ? "是" : "否",
                        f.getHandledBy(), f.getHandledAt(), f.getResolutionDescription(), f.getReissuedDispatchNo());
            }
            for (DebugRound r : rounds.getOrDefault(no, List.of())) {
                inspections.add(no, r.getRoundNo(), r.submissionDispatchNo(s.feedback), r.getDescription(),
                        person(r.getSubmittedBy(), r.getSubmittedSnapshot()),
                        r.getSubmittedAt(), person(r.getClaimedBy(), r.getClaimedSnapshot()), r.getClaimedAt(),
                        person(r.getInspectedBy(), r.getInspectedSnapshot()), r.getInspectedAt(), r.getInspectionResult() == null ? null
                                : r.getInspectionResult() == InspectionResult.QUALIFIED ? "合格" : "不合格", r.getInspectionRemark(), r.getCorrectionReason());
            }
            for (DebugDefect d : sizes.getOrDefault(no, List.of())) {
                defects.add(no, d.getRoundNo(), d.getSeq(), d.getDimensionName(), d.getStandard(), d.getMeasured());
            }
        }
        return List.of(main.build(), dispatches.build(), feedback.build(), inspections.build(), defects.build());
    }
}
