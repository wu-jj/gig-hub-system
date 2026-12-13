package com.scxd.gig.report.service;

import com.scxd.gig.purchase.entity.PurchaseItem;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseApprovalResult;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO.Row;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.dto.ReportSheet;
import com.scxd.gig.report.repository.ReportRepository;
import com.scxd.gig.report.service.ReportTable.Key;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.scxd.gig.purchase.enums.PurchaseOrderStatus.*;
import static com.scxd.gig.report.service.ReportValues.*;

/** 以采购版本为查询行。版本分析保留历次决定，物品和有效申请只用整组当前有效版。 */
record PurchaseReport(ReportRepository repository, Map<Long, String> shops) {

    ReportResult analyze(ReportQuery q, LocalDateTime asOf, boolean export) {
        List<Sample> rows = load(q);
        var table = new ReportTable<>(q, asOf, rows);
        Map<String, Sample> groups = new LinkedHashMap<>();
        for (Sample s : rows) groups.merge(s.o.getGroupNo(), s, (a, b) -> a.o.getVersion() > b.o.getVersion() ? a : b);
        List<Sample> effective = rows.stream().filter(Sample::effective).toList();
        List<Sample> approvals = rows.stream().filter(s -> s.o.getApprovalResult() != null).toList();
        List<Sample> arrived = rows.stream().filter(s -> s.o.getArrivedAt() != null).toList();
        table.count("TOTAL", "有效申请", effective, "整组最新且未被驳回的版本，提交日须在所选范围内");
        table.count("GROUPS", "涉及申请组", List.copyOf(groups.values()), "包含已驳回的申请组，下钻展示筛选内各组最高版本");
        table.count("VERSIONS", "提交版本", rows, "按各版本提交日期归属，保留全部版本");
        table.count("RESUBMITTED", "驳回重提", rows.stream().filter(s -> s.o.getVersion() > 1).toList(), "重提形成的新版本数");
        table.count("REJECTED", "驳回版本", rows.stream().filter(s -> s.o.getStatus() == REJECTED).toList(), "当前状态为已驳回的版本数");
        table.count("APPROVALS", "已审批", approvals, "有审批决定的版本数，含批准和驳回");
        table.count("ARRIVED", "已到货", arrived, "已记录到货时间的版本，含已领用");
        table.count("RECEIVED", "已领用", rows.stream().filter(Sample::received).toList(), "已由实际领用人完成领用的版本");
        table.mean("ARRIVAL_AVG", "平均到货时长", rows, Sample::arrival, "采购登记开始至到货，仅计起止完整且未倒置的版本");
        table.mean("CYCLE_AVG", "平均申请到货周期", rows, Sample::cycle, "版本提交至到货，仅计起止完整且未倒置的版本");
        table.count("ANOMALY", "时间异常", rows.stream().filter(s -> s.anomaly() != null).toList(), "时间倒置或已到货版本缺少关键时间");
        table.group("PERIOD", "提交版本趋势", rows, s -> table.period(s.o.getSubmittedAt()), Sample::received, PurchaseReport::summary);
        table.group("STATUS", "版本状态", rows, s -> Key.text(s.status()), null, null);
        table.group("WORKSHOP", "车间", rows, s -> workshop(s.o.getWorkshopId(), s.shop), Sample::received, PurchaseReport::summary);
        table.group("EMPLOYEE", "申请人", rows, s -> employee(s.o.getRequesterId(), s.requester), Sample::received, PurchaseReport::summary);
        table.group("APPROVER", "实际审批人", approvals, s -> employee(s.o.getApprovalBy(), s.approver), null, list ->
                "批准 " + list.stream().filter(s -> s.o.getApprovalResult() == PurchaseApprovalResult.APPROVED).count()
                        + " 版，驳回 " + list.stream().filter(s -> s.o.getApprovalResult() == PurchaseApprovalResult.REJECTED).count() + " 版");
        table.group("BUYER", "实际采购人", rows.stream().filter(s -> s.o.getProcuringBy() != null).toList(),
                s -> employee(s.o.getProcuringBy(), person(s.o.getProcuringBy(), s.o.getProcuringSnapshot())), null,
                list -> "平均到货 " + minutes(ReportTable.average(list, Sample::arrival)));
        table.many("ITEM", "有效申请物品（名称、规格、单位分别汇总）", effective, s -> s.quantities.keySet(),
                null, (key, list) -> "申请 " + list.size() + " 次，数量 "
                        + list.stream().map(s -> s.quantities.get(key).amount()).reduce(BigDecimal.ZERO, BigDecimal::add)
                        .stripTrailingZeros().toPlainString() + " " + list.get(0).quantities.get(key).unit());
        return table.result(Sample::row, export, this::sheets);
    }

    private static String summary(List<Sample> list) {
        return "有效申请 " + list.stream().filter(Sample::effective).count() + " 单，重提 "
                + list.stream().filter(s -> s.o.getVersion() > 1).count() + " 版，平均到货 "
                + minutes(ReportTable.average(list, Sample::arrival));
    }

    private List<Sample> load(ReportQuery q) {
        if (shops.isEmpty()) return List.of();
        List<PurchaseOrder> orders = repository.purchases(q, shops.keySet());
        var latest = repository.latestVersions(shops.keySet(), orders.stream().map(PurchaseOrder::getGroupNo).distinct().toList());
        var items = repository.items(orders.stream().map(PurchaseOrder::getPurchaseNo).toList());
        List<Sample> rows = new ArrayList<>();
        for (PurchaseOrder o : orders) {
            String requester = person(o.getRequesterId(), o.getRequesterSnapshot());
            String approver = person(o.getApprovalBy(), o.getApprovalSnapshot());
            if (!matches(q.employee(), requester, approver)) continue;
            var lines = items.getOrDefault(o.getPurchaseNo(), List.of());
            if (!matches(q.keyword(), o.getPurchaseNo(), o.getGroupNo(), o.getRepairNo())
                    && lines.stream().noneMatch(i -> matches(q.keyword(), i.getName(), i.getSpecification(), i.getPurpose()))) continue;
            Map<Key, Quantity> quantities = new LinkedHashMap<>();
            for (PurchaseItem item : lines) {
                quantities.merge(itemKey(item), new Quantity(item.getQuantity(), show(item.getUnit()).strip()), Quantity::add);
            }
            rows.add(new Sample(o, shops.get(o.getWorkshopId()), requester, approver, lines, quantities,
                    o.isLatestOf(latest.get(o.getGroupNo())) && o.getStatus() != REJECTED));
        }
        return rows;
    }

    private record Quantity(BigDecimal amount, String unit) {
        Quantity add(Quantity item) { return new Quantity(amount.add(item.amount), unit); }
    }

    /** 名称、规格和单位逐项做长度前缀编码，避免分隔符出现在原文中导致不同物品被合并。 */
    private static Key itemKey(PurchaseItem i) {
        String name = i.getName().strip();
        String spec = show(i.getSpecification()).strip();
        String unit = show(i.getUnit()).strip();
        return new Key(name.length() + ":" + name + spec.length() + ":" + spec + unit,
                name + " · " + spec + " · " + unit);
    }

    private record Sample(PurchaseOrder o, String shop, String requester, String approver, List<PurchaseItem> items,
                          Map<Key, Quantity> quantities, boolean effective) {
        boolean received() { return o.getStatus() == RECEIVED; }
        Long arrival() { return duration(o.getProcuringAt(), o.getArrivedAt()); }
        Long cycle() { return duration(o.getSubmittedAt(), o.getArrivedAt()); }
        String status() {
            return switch (o.getStatus()) {
                case PENDING_APPROVAL -> "待审批";
                case APPROVED -> "已批准";
                case REJECTED -> "已驳回";
                case PROCURING -> "采购中";
                case ARRIVED -> "已到货";
                case RECEIVED -> "已领用";
            };
        }
        String anomaly() {
            if (inverted(o.getSubmittedAt(), o.getApprovalAt()) || inverted(o.getApprovalAt(), o.getProcuringAt())
                    || inverted(o.getSubmittedAt(), o.getArrivedAt()) || inverted(o.getProcuringAt(), o.getArrivedAt())
                    || inverted(o.getArrivedAt(), o.getReceivedAt())) return "采购时间倒置";
            if ((o.getStatus() == ARRIVED || received()) && (arrival() == null || cycle() == null)) return "到货时长缺少起止时间";
            return null;
        }
        Row row() {
            String goods = items.stream().map(i -> join(i.getName(), i.getSpecification(),
                            i.getQuantity().stripTrailingZeros().toPlainString(), show(i.getUnit())))
                    .collect(Collectors.joining("，"));
            // 待审批没有经办人和决定时间，在明细中只显示一次进度，导出保留原始空值。
            String approval = o.getApprovalAt() == null && o.getApprovalBy() == null
                    ? "尚未审批" : "审批 " + approver + " " + show(o.getApprovalAt());
            return new Row(o.getPurchaseNo(), shop, o.getGroupNo() + " V" + o.getVersion() + " · " + o.getRepairNo(),
                    requester, status(), o.getSubmittedAt(), goods + " · " + approval
                    + " · 登记 " + show(o.getProcuringAt()) + " · 到货 " + show(o.getArrivedAt())
                    + " · 到货时长 " + minutes(arrival()) + " · 申请到货周期 " + minutes(cycle())
                    + " · 领用 " + show(o.getReceivedAt()), anomaly());
        }
    }

    private List<ReportSheet> sheets(List<Sample> rows) {
        Sheet versions = new Sheet("采购版本", "采购组", "采购单号", "版本", "上一版本单号", "关联维修单", "车间", "状态", "当前有效",
                "申请人", "提交时间", "审批人", "审批时间", "决定", "审批或驳回原因", "采购人", "采购登记时间", "采购说明",
                "到货登记人", "到货时间", "当前领用责任人编号", "实际领用人", "领用时间", "到货时长（分钟）", "申请到货周期（分钟）", "数据异常");
        Sheet goods = new Sheet("采购物品", "采购组", "采购单号", "版本", "关联维修单", "当前有效", "序号", "物品", "规格", "数量", "单位", "用途");
        for (Sample s : rows) {
            PurchaseOrder o = s.o;
            String active = s.effective ? "是" : "否";
            versions.add(o.getGroupNo(), o.getPurchaseNo(), o.getVersion(), o.getPreviousPurchaseNo(), o.getRepairNo(),
                    s.shop, s.status(), active, s.requester, o.getSubmittedAt(), s.approver, o.getApprovalAt(),
                    o.getApprovalResult() == null ? null : o.getApprovalResult() == PurchaseApprovalResult.APPROVED ? "批准" : "驳回",
                    o.getApprovalReason(), person(o.getProcuringBy(), o.getProcuringSnapshot()), o.getProcuringAt(),
                    o.getProcuringDescription(), person(o.getArrivedBy(), o.getArrivedSnapshot()), o.getArrivedAt(),
                    o.getCurrentReceiverId(), person(o.getReceivedBy(), o.getReceivedSnapshot()), o.getReceivedAt(),
                    s.arrival(), s.cycle(), s.anomaly());
            for (PurchaseItem i : s.items) {
                goods.add(o.getGroupNo(), o.getPurchaseNo(), o.getVersion(), o.getRepairNo(), active, i.getSeq(),
                        i.getName(), i.getSpecification(), i.getQuantity(), i.getUnit(), i.getPurpose());
            }
        }
        return List.of(versions.build(), goods.build());
    }
}
