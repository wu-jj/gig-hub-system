package com.scxd.gig.report.service;

import com.scxd.gig.debug.entity.*;
import com.scxd.gig.debug.enums.AssignType;
import com.scxd.gig.debug.enums.RoundReasonType;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.organization.entity.ProductionLine;
import com.scxd.gig.purchase.entity.PurchaseItem;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseApprovalResult;
import com.scxd.gig.repair.entity.*;
import com.scxd.gig.repair.enums.*;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO.*;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.dto.ReportSheet;
import com.scxd.gig.report.repository.ReportRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

/** 同一批业务实体同时核对指标、分组、下钻和导出的原始时间及单号。 */
class ReportAnalysisServiceTest {
    private static final Set<Long> SCOPE = Set.of(5L);
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 12, 8, 0);
    private static final String PERSON = "{\"name\":\"张师傅\",\"employeeNo\":\"A01\"}";
    private final ReportRepository data = mock(ReportRepository.class);
    private final ReportAnalysisService analysis = new ReportAnalysisService(data);

    @Test
    @DisplayName("无权车间不读取数据，空范围计数为零，比例及时长没有分母时保持空值")
    void emptyScope() {
        var query = new ReportQuery("REPAIR", START.toLocalDate(), START.toLocalDate(), "DAY", 6L,
                null, null, null, null, null, null, null, null, null, null, null, 1);
        ReportResult result = analysis.analyze(query, SCOPE, START, true);
        verifyNoInteractions(data);
        value(result, "TOTAL", "0");
        assertThat(metric(result, "FIRST_FIX_RATE").value()).isNull();
        assertThat(metric(result, "DOWNTIME").value()).isNull();
        assertThat(metric(result, "WORK_AVG").samples()).isZero();
        assertThat(result.sheets()).allMatch(s -> s.rows().isEmpty());
    }

    @Test
    @DisplayName("首派人员与日期决定归属，重派、反馈及作废分别计数，检验尺寸只导出下钻范围")
    void debugFirstDispatch() {
        DebugOrder a = debug("A"), b = debug("B"), c = debug("C");
        a.complete(START.plusHours(2));
        b.startRework(2);
        c.backToPendingPrep();
        c.dispatch(2, 8L, "{\"name\":\"李师傅\"}", START.plusMonths(1));
        c.backToPendingPrep();
        DebugOrder prep = draft("D"), voided = debug("E"), preVoided = draft("F");
        voided.voidOrder("重复", 2L, START);
        preVoided.voidOrder("取消", 2L, START);
        List<DebugOrder> day = List.of(a, b, c, prep, voided, preVoided);
        List<DebugOrder> month = new ArrayList<>(day);
        DebugOrder g = debug("G");
        g.complete(START.plusDays(3));
        month.addAll(List.of(g, debug("H")));
        when(data.debug(any(), eq(SCOPE))).thenReturn(day).thenReturn(month);
        Map<String, List<DebugDispatch>> dispatches = new HashMap<>();
        for (DebugOrder o : month) {
            if (o.getFirstDispatchedAt() != null) dispatches.put(o.getOrderNo(), List.of(dispatch(o.getOrderNo(), 1, 7L)));
        }
        dispatches.put("C", List.of(dispatch("C", 2, 8L), dispatch("C", 1, 7L)));
        when(data.dispatches(anyList())).thenReturn(dispatches);
        when(data.feedbacks(anyList())).thenReturn(Map.of("C", List.of(feedback("F1"), feedback("F2"))));
        when(data.workshops(SCOPE)).thenReturn(Map.of(5L, "一车间"));
        var dayQuery = new ReportQuery("DEBUG", START.toLocalDate(), START.toLocalDate(), "DAY", null,
                null, null, null, null, null, null, null, null, null, null, null, 1);
        var daily = analysis.analyze(dayQuery, SCOPE, START.plusMonths(2), false);
        assertThat(entries(daily, "PERIOD")).extracting(Entry::key).containsExactly("2026-12-12");
        value(daily, "TOTAL", "3");
        value(daily, "COMPLETED", "1");
        value(daily, "ACTIVE", "2");
        value(daily, "COMPLETION_RATE", "33.33");
        value(daily, "REWORK_ORDERS", "1");
        value(daily, "FEEDBACK_ORDERS", "1");
        value(daily, "FEEDBACK_COUNT", "2");
        value(daily, "PREPARING", "1");
        value(daily, "VOIDED", "1");
        value(daily, "PRE_DISPATCH_VOIDED", "1");
        assertThat(entries(daily, "EMPLOYEE")).singleElement().satisfies(e -> {
            assertThat(e.label()).contains("张师傅", "A01");
            assertThat(e.count()).isEqualTo(3);
            assertThat(e.completed()).isEqualTo(1);
        });
        assertThat(daily.sheets()).isEmpty();
        verify(data, never()).defects(anyList());

        when(data.inspections(anyList())).thenReturn(Map.of("C",
                List.of(DebugRound.of("C", 1, 1, RoundReasonType.FIRST, "说明", null, null, "op"))));
        when(data.defects(anyList())).thenReturn(Map.of(
                "A", List.of(DebugDefect.of("A", 1, 1, "外径", "10", "9")),
                "C", List.of(DebugDefect.of("C", 1, 1, "内径", "12", "13"))));
        var monthQuery = new ReportQuery("DEBUG", START.toLocalDate().withDayOfMonth(1), START.toLocalDate().withDayOfMonth(31),
                "MONTH", null, null, null, null, null, null, null, null, null, "FEEDBACK_COUNT", null, null, 1);
        var monthly = analysis.analyze(monthQuery, SCOPE, START.plusMonths(2), true);
        assertThat(entries(monthly, "PERIOD")).extracting(Entry::key).containsExactly("2026-12");
        value(monthly, "TOTAL", "5");
        value(monthly, "COMPLETED", "2");
        value(monthly, "ACTIVE", "3");
        assertThat(monthly.report().total()).isOne();
        assertThat(monthly.report().rows().get(0).date()).isEqualTo(START);
        assertThat(sheet(monthly, "调试单").rows()).hasSize(1);
        assertThat(sheet(monthly, "调试派发").rows()).hasSize(2);
        assertThat(sheet(monthly, "准备反馈").rows()).hasSize(2);
        assertThat(sheet(monthly, "检验尺寸").rows()).singleElement().satisfies(row -> assertThat(row).contains("C", "内径"));
        verify(data).defects(List.of("C"));
    }

    @Test
    @DisplayName("组合筛选后仍按首派人统计，旧单导出按第 2 批送检、第 1 批反馈，重派不增单")
    void debugFilters() {
        var line = new ProductionLine();
        line.setId(1L);
        line.setWorkshopId(5L);
        line.setCode("L-15");
        line.setName("测试线");
        var first = debug("D-1");
        first.dispatch(2, 8L, "{\"name\":\"其他人\"}", START.plusDays(2));
        var second = debug("D-2");
        var other = DebugDispatch.of("D-2", 1, AssignType.DESIGNATED, 9L, "{\"name\":\"其他人\"}", null,
                2L, PERSON, START, "op");
        when(data.workshops(SCOPE)).thenReturn(Map.of(5L, "一车间"));
        when(data.lines(SCOPE)).thenReturn(Map.of(1L, line));
        when(data.debug(any(), eq(SCOPE))).thenReturn(List.of(first, second));
        when(data.dispatches(anyList())).thenReturn(Map.of("D-1", List.of(dispatch("D-1", 1, 7L),
                dispatch("D-1", 2, 8L)), "D-2", List.of(other)));
        var feedback = DebugFeedback.of("F1", "D-1", 1, 1, "夹具", "缺夹具", 7L, PERSON, START.plusDays(1), "op");
        feedback.markHandled(2L, START.plusDays(2), "重新派发", 2);
        when(data.feedbacks(anyList())).thenReturn(Map.of("D-1", List.of(feedback)));
        var oldRound = DebugRound.of("D-1", 1, 1, RoundReasonType.FIRST, null, null, null, "op");
        oldRound.submit(1, 8L, "其他人", START.plusDays(2).plusMinutes(2), null);
        when(data.inspections(List.of("D-1"))).thenReturn(Map.of("D-1", List.of(oldRound)));
        var q = new ReportQuery("DEBUG", START.toLocalDate(), START.toLocalDate(), "DAY", 5L,
                "l-15", "机床", "a01", "型号", "工序", null, null, "程序", null, null, null, 1);
        var result = analysis.analyze(q, Set.of(5L, 6L), START.plusDays(3), true);
        assertThat(result.report().rows()).extracting(Row::no).containsExactly("D-1");
        value(result, "TOTAL", "1");
        value(result, "FEEDBACK_COUNT", "1");
        assertThat(sheet(result, "调试单").rows()).hasSize(1);
        assertThat(sheet(result, "调试检验").rows()).singleElement().satisfies(row -> assertThat(row).startsWith("D-1", 1, 2));
        assertThat(sheet(result, "准备反馈").rows()).singleElement().satisfies(row -> assertThat(row).startsWith("D-1", "F1", 1, 1));
        assertThat(oldRound.getDispatchNo()).isOne();
        verify(data).debug(q, SCOPE);
    }

    @Test
    @DisplayName("仅选择采购组旧版本时，历史提交可见，当前有效申请和物品不能重复计算")
    void latestOutsideRange() {
        PurchaseOrder first = purchase("P1", "G", 1);
        first.approve(PurchaseApprovalResult.REJECTED, "说明", 2L, PERSON, START.plusMinutes(2));
        when(data.purchases(any(), eq(SCOPE))).thenReturn(List.of(first));
        when(data.latestVersions(eq(SCOPE), anyList())).thenReturn(Map.of("G", 2));
        when(data.items(anyList())).thenReturn(Map.of("P1", List.of(item("P1", 1, "件", "2"))));
        var result = report("PURCHASE", null, null, null, 1, true);
        value(result, "TOTAL", "0");
        value(result, "VERSIONS", "1");
        value(result, "GROUPS", "1");
        assertThat(entries(result, "ITEM")).isEmpty();
        assertThat(sheet(result, "采购物品").rows()).hasSize(1);
    }

    @Test
    @DisplayName("返工按轮取整，工时包含待料，跨单同机停机合并，实际接单与主任验收独立归集")
    void repairDurations() {
        RepairOrder a = repair("A", 10L), b = repair("B", 10L), c = repair("C", 11L);
        a.confirmRework(2);
        a.confirmSuccess(START.plusMinutes(110));
        b.confirmSuccess(START.plusMinutes(80));
        c.relate("原单");
        for (RepairOrder order : List.of(a, b)) {
            setField(order, "downtimeStart", START.plusMinutes(20));
            setField(order, "downtimeEnd", START.plusMinutes(70));
        }
        RepairRound first = round("A", 1, 15, 75);
        first.confirm(RepairConfirmResult.REWORK, 20L, PERSON, START.plusMinutes(80), "返工");
        RepairRound second = round("A", 2, 85, 105);
        second.confirm(RepairConfirmResult.SUCCESS, 20L, PERSON, START.plusMinutes(110), null);
        RepairAssignment assignment = RepairAssignment.dispatch(a, 1, 7L, false, null, 2L, START, false);
        assignment.accept(START.plusMinutes(5));
        RepairAssignment proxy = RepairAssignment.dispatch(a, 2, 8L, false, null, 2L, START, false);
        proxy.start(START, true);
        when(data.repairs(any(), eq(SCOPE))).thenReturn(List.of(a, b, c));
        when(data.rounds(anyList())).thenReturn(Map.of("A", List.of(first, second), "B", List.of(round("B", 1, 15, 75)),
                "C", List.of(round("C", 1, 10, null))));
        when(data.waits(anyList())).thenReturn(Map.of("A", List.of(waiting("A", 30, 55), waiting("A", 40, 60)),
                "B", List.of(waiting("B", 40, 65)), "C", List.of(waiting("C", 20, null), waiting("C", 40, null))));
        when(data.assignments(anyList())).thenReturn(Map.of("A", List.of(assignment, proxy)));
        var result = report("REPAIR", null, null, null, 1, true);
        value(result, "TOTAL", "3");
        value(result, "COMPLETED", "2");
        value(result, "ACTIVE", "1");
        value(result, "WORK_AVG", "70");
        value(result, "CYCLE_AVG", "95");
        value(result, "RESPONSE_AVG", "8.33");
        value(result, "FIRST_FIX_RATE", "50");
        value(result, "ON_TIME_RATE", "50");
        value(result, "REWORK_COUNT", "1");
        value(result, "OVERDUE", "1");
        value(result, "WAIT_AVG", "27.5");
        value(result, "WAIT_OPEN", "100");
        value(result, "WORK_ONGOING", "110");
        value(result, "DOWNTIME", "50");
        value(result, "WAIT_DOWNTIME", "35");
        value(result, "MISSING_DOWNTIME", "1");
        value(result, "REPEAT", "1");
        assertThat(entries(result, "MACHINE").get(0).detail()).contains("重复 1 次", "停机 50 分钟");
        assertThat(entries(result, "ACCEPTOR")).extracting(Entry::key).containsExactly("7");
        assertThat(entries(result, "CONFIRMER").get(0).detail()).contains("2 次");
        assertThat(entries(result, "FAULT_WORD").get(0).count()).isEqualTo(3);
        assertThat(result.report().rows().get(result.report().rows().size() - 1).detail()).contains("关联原单 原单");
        assertThat(sheet(result, "维修轮次").rows()).hasSize(4);
        // 合并仅用于计算时长。两张已完单各有两段和一段，未完单另有两段未闭合待料。
        assertThat(sheet(result, "原始待料区间").rows()).extracting(row -> row.get(0))
                .containsExactly("A", "A", "B", "C", "C");
        assertThat(sheet(result, "主修派工").rows()).hasSize(2);
        assertThat(sheet(result, "维修单").rows().get(0)).contains(10L, 80L, 30L, 110L, START.plusMinutes(5));
        var samples = report("REPAIR", "WORK_AVG", null, null, 1, true);
        assertThat(samples.report().rows()).extracting(Row::no).containsExactly("A", "B");
        value(samples, "TOTAL", "3");
        assertThat(sheet(samples, "维修轮次").rows()).hasSize(3);
    }

    @Test
    @DisplayName("已完工时覆盖待验收与返工中已完轮，零分钟只保留在明细和响应，平均与下钻导出同源")
    void repairAveragesUsePositiveClosedMinutesAcrossActiveOrders() {
        RepairOrder a = repair("A", 1L), b = repair("B", 2L), c = repair("C", 3L), d = repair("D", 4L);
        a.transition(RepairOrderStatus.WAIT_CONFIRM, 4L, START.plusMinutes(26));
        b.confirmRework(2);
        c.confirmSuccess(START.plusMinutes(8));
        d.voidOrder("重复", 2L, START.plusMinutes(80));
        when(data.repairs(any(), eq(SCOPE))).thenReturn(List.of(a, b, c, d));
        when(data.rounds(anyList())).thenReturn(Map.of(
                "A", List.of(round("A", 1, 5, 25)),
                "B", List.of(round("B", 1, 11, 51), round("B", 2, 70, null)),
                "C", List.of(round("C", 1, 5, 5)),
                "D", List.of(round("D", 1, 10, 70))));
        when(data.waits(anyList())).thenReturn(Map.of(
                "A", List.of(waiting("A", 6, 12), waiting("A", 10, 16)),
                "B", List.of(waiting("B", 71, null)),
                "C", List.of(waiting("C", 5, 5)),
                "D", List.of(waiting("D", 15, 60))));

        var work = report("REPAIR", "WORK_AVG", null, null, 1, true);
        value(work, "WORK_AVG", "30");
        value(work, "WORK_ONGOING", "50");
        value(work, "CYCLE_AVG", "8");
        value(work, "RESPONSE_AVG", "2");
        assertThat(metric(work, "WORK_AVG").samples()).isEqualTo(2L);
        assertThat(metric(work, "RESPONSE_AVG").samples()).isEqualTo(3L);
        assertThat(metric(work, "CYCLE_AVG").samples()).isEqualTo(1L);
        assertThat(work.report().rows()).extracting(Row::no).containsExactly("A", "B");
        assertThat(sheet(work, "维修单").rows()).extracting(row -> row.get(0)).containsExactly("A", "B");
        assertThat(sheet(work, "维修轮次").rows()).extracting(row -> row.get(0)).containsExactly("A", "B", "B");
        assertThat(entries(work, "WORKSHOP").get(0).detail()).contains("平均已完工时 30.00 分钟");

        var wait = report("REPAIR", "WAIT_AVG", null, null, 1, true);
        value(wait, "WAIT_AVG", "10");
        assertThat(metric(wait, "WAIT_AVG").samples()).isEqualTo(1L);
        assertThat(wait.report().rows()).extracting(Row::no).containsExactly("A");
        assertThat(sheet(wait, "原始待料区间").rows()).extracting(row -> row.get(0)).containsExactly("A", "A");

        var all = report("REPAIR", null, null, null, 1, true);
        assertThat(all.report().rows().get(2).detail()).contains("已完工时 0 分钟", "待料 0 分钟");
        var main = sheet(all, "维修单");
        assertThat(main.rows().get(2).get(main.headers().indexOf("已完工时（分钟）"))).isEqualTo(0L);
        assertThat(main.rows().get(2).get(main.headers().indexOf("已结束待料（分钟）"))).isEqualTo(0L);
    }

    @Test
    @DisplayName("缺少轮次或时间倒置仅剔除对应无效时长，下钻可核对异常原单，作废不计样本")
    void badTimes() {
        RepairOrder a = repair("A", 1L), b = repair("B", 2L), c = repair("C", 3L);
        a.confirmRework(2);
        a.confirmSuccess(START.plusMinutes(80));
        b.confirmSuccess(START.minusMinutes(1));
        setField(b, "downtimeStart", START);
        setField(b, "downtimeEnd", START.minusMinutes(10));
        c.voidOrder("重复", 2L, START);
        when(data.repairs(any(), eq(SCOPE))).thenReturn(List.of(a, b, c));
        when(data.rounds(anyList())).thenReturn(Map.of("A", List.of(round("A", 1, 15, 75)),
                "B", List.of(round("B", 1, 3, 2)), "C", List.of(round("C", 1, 20, 50))));
        var result = report("REPAIR", "ANOMALY", null, null, 1, false);
        assertThat(metric(result, "WORK_AVG").value()).isNull();
        assertThat(metric(result, "DOWNTIME").value()).isNull();
        value(result, "CYCLE_AVG", "80");
        value(result, "RESPONSE_AVG", "10");
        value(result, "VOIDED", "1");
        value(result, "MISSING", "1");
        assertThat(result.report().rows()).extracting(Row::no).containsExactly("A", "B");
        assertThat(result.report().rows().get(result.report().rows().size() - 1).anomaly()).contains("接单与首轮到岗时间倒置", "停机时间倒置");
    }

    @Test
    @DisplayName("采购以组去重且保留驳回和重提，物品同版本同规格同单位合并，不合并异单位")
    void purchases() {
        PurchaseOrder p1 = purchase("P1", "G", 1), p2 = purchase("P2", "G", 2), p3 = purchase("P3", "H", 1);
        p1.approve(PurchaseApprovalResult.REJECTED, "重提", 2L, PERSON, START.plusMinutes(1));
        p2.approve(PurchaseApprovalResult.APPROVED, null, 2L, PERSON, START.plusMinutes(2));
        p2.procure(2L, PERSON, START.plusMinutes(10), "采购");
        p2.arrive(2L, PERSON, START.plusMinutes(55));
        p2.receive(7L, PERSON, START.plusHours(1));
        when(data.purchases(any(), eq(SCOPE))).thenReturn(List.of(p1, p2, p3));
        when(data.latestVersions(eq(SCOPE), anyList())).thenReturn(Map.of("G", 2, "H", 1));
        when(data.items(anyList())).thenReturn(Map.of(
                "P1", List.of(item("P1", 1, "件", "50")),
                "P2", List.of(item("P2", 1, "件", "1.2"), item("P2", 2, "件", "2.3"), item("P2", 3, "箱", "4")),
                "P3", List.of(item("P3", 1, "件", "1"))));
        var result = report("PURCHASE", null, null, null, 1, true);
        value(result, "TOTAL", "2");
        value(result, "GROUPS", "2");
        value(result, "VERSIONS", "3");
        value(result, "RESUBMITTED", "1");
        value(result, "REJECTED", "1");
        value(result, "ARRIVAL_AVG", "45");
        value(result, "CYCLE_AVG", "55");
        assertThat(entries(result, "ITEM")).hasSize(2);
        assertThat(entries(result, "ITEM").get(0).detail()).contains("申请 2 次", "4.5 件");
        assertThat(entries(result, "APPROVER").get(0).detail()).contains("批准 1 版", "驳回 1 版");
        assertThat(sheet(result, "采购版本").rows()).hasSize(3);
        assertThat(sheet(result, "采购物品").rows()).hasSize(5);
        var drill = report("PURCHASE", null, "ITEM", entries(result, "ITEM").get(0).key(), 1, true);
        assertThat(drill.report().rows()).extracting(Row::no).containsExactly("P2", "P3");
        assertThat(sheet(drill, "采购版本").rows()).hasSize(2);
        value(drill, "VERSIONS", "3");
    }

    @Test
    @DisplayName("周一开周，分页不影响汇总或导出，选中的分组可核对全部版本")
    void pagination() {
        List<PurchaseOrder> versions = IntStream.rangeClosed(1, 32).mapToObj(i -> purchase("P" + i, "G" + i, 1)).toList();
        when(data.purchases(any(), eq(SCOPE))).thenReturn(versions);
        var result = report("PURCHASE", null, "PERIOD", "2026-12-07", 2, true);
        assertThat(result.report().total()).isEqualTo(32);
        assertThat(result.report().rows()).extracting(Row::no).containsExactly("P31", "P32");
        assertThat(result.report().rows()).allSatisfy(row ->
                assertThat(row.detail()).contains("尚未审批").doesNotContain("未采集 未采集"));
        assertThat(sheet(result, "采购版本").rows()).hasSize(32);
        assertThatThrownBy(() -> report("PURCHASE", "UNKNOWN", null, null, 1, false)).isInstanceOf(ServiceException.class);
    }

    private ReportResult report(String domain, String metric, String dimension, String key, int page, boolean export) {
        when(data.workshops(SCOPE)).thenReturn(Map.of(5L, "一车间"));
        var query = new ReportQuery(domain, START.toLocalDate(), START.toLocalDate(), "WEEK", null,
                null, null, null, null, null, null, null, null, metric, dimension, key, page);
        return analysis.analyze(query, SCOPE, START.plusHours(2), export);
    }

    private Metric metric(ReportResult result, String key) {
        return result.report().metrics().stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow();
    }

    private void value(ReportResult result, String key, String expected) {
        assertThat(metric(result, key).value()).as(key).isEqualByComparingTo(expected);
    }

    private List<Entry> entries(ReportResult result, String dimension) {
        return result.report().groups().stream().filter(g -> g.dimension().equals(dimension)).findFirst().orElseThrow().entries();
    }

    private ReportSheet sheet(ReportResult result, String name) {
        return result.sheets().stream().filter(s -> s.name().equals(name)).findFirst().orElseThrow();
    }

    private DebugOrder draft(String no) {
        return DebugOrder.pendingPrep(no, 1L, 5L, 1L, 2L, "A", "机床", 1L, "型号", 1L, "工序",
                "程序", null, null, 2L);
    }

    private DebugOrder debug(String no) {
        DebugOrder order = draft(no);
        order.dispatch(1, 7L, PERSON, START);
        return order;
    }

    private DebugDispatch dispatch(String no, int number, Long id) {
        return DebugDispatch.of(no, number, AssignType.DESIGNATED, id, PERSON, null, 2L, PERSON, START, "op");
    }

    private DebugFeedback feedback(String no) {
        return DebugFeedback.of(no, "C", 1, 1, "工位", "缺件", 7L, PERSON, START, "op");
    }

    private RepairOrder repair(String no, Long machine) {
        RepairOrder order = RepairOrder.dispatched(no, 1L, 5L, RepairObjectType.EQUIPMENT, machine,
                "A" + machine, "设备", null, "机床", "A", null, "抖动，抖动", "主轴", RepairUrgency.NORMAL,
                START.plusMinutes(80), null, null, 7L, PERSON, 2L, PERSON, START);
        order.accept(START.plusMinutes(5));
        return order;
    }

    private RepairRound round(String no, int number, int from, Integer to) {
        var r = RepairRound.of(no, number, number == 1 ? RepairRoundReasonType.FIRST : RepairRoundReasonType.REWORK,
                null, null, "op");
        r.markArrived(START.plusMinutes(from));
        if (to != null) r.markFinished(START.plusMinutes(to).plusSeconds(45));
        return r;
    }

    private RepairWaitRecord waiting(String no, int from, Integer to) {
        RepairWaitRecord record = RepairWaitRecord.of(no, 1, "P", START.plusMinutes(from), 7L, "op");
        if (to != null) record.end(START.plusMinutes(to), 7L, null);
        return record;
    }

    private PurchaseOrder purchase(String no, String group, int version) {
        return PurchaseOrder.submitted(no, group, version, version == 1 ? null : "P1", "A", 1L, 5L, 7L, PERSON, START);
    }

    private PurchaseItem item(String no, int seq, String unit, String quantity) {
        return PurchaseItem.of(no, seq, "轴承", "A", new BigDecimal(quantity), unit, "维修");
    }
}
