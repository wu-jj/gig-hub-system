package com.scxd.gig.workflow.service;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.notification.entity.BizTodo;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.workflow.dto.WorkflowMonitorDTO.*;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.repository.WorkflowMonitorRepository;
import com.scxd.gig.workflow.repository.WorkflowMonitorRepository.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static com.scxd.gig.repair.enums.RepairOrderStatus.*;
import static com.scxd.gig.workflow.dto.WorkflowMonitorDTO.State.*;
import static com.scxd.gig.workflow.service.DeadlineService.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

/** 验证监控快照的授权边界、轮次和计时来源，固定业务时钟覆盖跨夜边界。 */
class WorkflowMonitorServiceTest {
    private final WorkflowMonitorRepository data = mock(WorkflowMonitorRepository.class);
    private final WorkflowScopeService scope = mock(WorkflowScopeService.class);
    private final CurrentOperatorService operators = mock(CurrentOperatorService.class);
    private final RepairOrderRepository orders = mock(RepairOrderRepository.class);
    private final RepairWorkflowAccess access = mock(RepairWorkflowAccess.class);
    private final RosterService roster = mock(RosterService.class);
    private final WorkflowMonitorService service = new WorkflowMonitorService(scope, operators, data, orders, access, roster);
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 12, 2, 0);
    private final Workshop shop = new Workshop();
    private final RepairOrder order = repair("R1", 5L);

    WorkflowMonitorServiceTest() {
        shop.setFactoryId(1L);
        shop.setId(5L);
        shop.setName("一车间");
    }

    @Test
    @DisplayName("同厂未授权车间在读取人员或业务数据之前拒绝")
    void forbidden() {
        when(scope.readable(any(), eq(6L))).thenThrow(new ForbiddenException("无权访问"));
        assertThatThrownBy(() -> service.snapshot(6L)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(data, orders, access);
    }

    @Test
    @DisplayName("夜班跨零点按代班人计入在班，结束瞬间不再当班，多岗位不重复")
    void nightShift() {
        EmployeeShiftSchedule shift = new EmployeeShiftSchedule();
        shift.setEmployeeId(1L);
        shift.setAttendanceStatus("LEAVE");
        shift.setSubstituteId(2L);
        shift.setShiftType("NIGHT");
        shift.setStartAt(now.minusHours(5));
        shift.setEndAt(now.plusHours(5));
        List<Member> members = List.of(member(1), member(2), member(2), member(3));
        var result = new MonitorPeople(members, List.of(shift), now).snapshot();
        assertThat(result).extracting(Person::state).containsExactly(OFF_SHIFT, IDLE, UNSCHEDULED);
        assertThat(result).extracting(Person::shiftLabel).containsExactly("请假", "夜班（代班）", "未排班");
        assertThat(new MonitorPeople(members, List.of(shift), shift.getEndAt()).snapshot()).noneMatch(Person::onShift);
    }

    @Test
    @DisplayName("授权经理可看汇总，调试、采购详情仍按归属车间限制；已领取检验与旧候选待办不双计")
    void otherLines() {
        manager();
        DebugOrder debug = DebugOrder.pendingPrep("D1", 1L, 5L, 1L, 1L, "机1", "设备",
                1L, "型号", 2L, "工序", null, null, null, 3L);
        debug.dispatch(1, 1L, "", now);
        debug.submitForInspect();
        DebugRound round = DebugRound.of("D1", 1, 1, null, null, null, null, null);
        round.submit(1, 1L, "", now, null);
        round.claim(2L, "", now);
        when(data.debugOrders(1L, 5L)).thenReturn(List.of(debug));
        when(data.inspections(List.of("D1"))).thenReturn(List.of(round));
        PurchaseOrder purchase = PurchaseOrder.submitted("P1", "G1", 1, null, "R1", 1L, 5L, 1L, "", now);
        purchase.arrive(1L, "", now);
        purchase.transferReceiver(2L, 3L, now);
        when(data.purchases(1L, 5L)).thenReturn(List.of(purchase));
        when(data.todos(anyList())).thenReturn(List.of(
                BizTodo.of("T1", 1L, TodoType.DEBUG_INSPECT_CLAIM, AuditBusinessType.DEBUG, "D1"),
                BizTodo.of("T2", 1L, TodoType.PURCHASE_APPROVAL, AuditBusinessType.PURCHASE, "P1")));
        var rows = service.snapshot(5L).people();
        assertThat(rows.get(0).tasks()).isEmpty();
        assertThat(rows.get(1).tasks()).extracting(Task::role).containsExactly("检验", "领用");
        assertThat(rows.get(1).tasks()).noneMatch(Task::canOpen);
        assertThat(rows.get(1).state()).isEqualTo(WORKING);
    }

    @Test
    @DisplayName("外车间支援仅展示本人员承接状态，不披露外单内容，不重复列人")
    void support() {
        manager();
        Support support = mock(Support.class);
        when(support.getUserId()).thenReturn(1L);
        when(support.getState()).thenReturn("ACTIVE");
        when(data.support(1L, 5L, Set.of(1L, 2L))).thenReturn(List.of(support, support));
        var result = service.snapshot(5L);
        assertThat(result.people().get(0).tasks()).containsExactly(
                new Task("REPAIR", "", "跨车间协作", "协作", "协作中", null, false));
        assertThat(result.issues()).isEmpty();
        verify(data, never()).approvals(any(), any(), any());
    }

    @Test
    @DisplayName("外单被借车间只显示本人经办的增援审批，其他人员及异常不进入当前快照")
    void incomingApproval() {
        RepairOrder external = repair("OUT", 6L);
        RepairAssignment main = assignment(external, 1, 2, false, false);
        external.assign(main, "");
        RepairAssignment helper = assignment(external, 2, 1, true, true);
        RepairException approval = RepairException.report("E", helper, "HELPER_APPROVAL", 7L, now, 2L);
        setField(approval, "id", 9L);
        when(data.assignments(List.of("OUT"))).thenReturn(List.of(main, helper));
        List<Contact> contacts = List.of(contact(1), contact(2));
        when(data.contacts(eq(1L), anySet())).thenReturn(contacts);
        var people = people();
        var issues = new MonitorRepairs(people, now, true, roster).collect(data, shop, List.of(external), List.of(approval));
        assertThat(issues).extracting(Issue::type).containsExactly("HELPER_APPROVAL");
        assertThat(people.snapshot().get(0).tasks()).isEmpty();
        assertThat(people.snapshot().get(1).tasks()).extracting(Task::role).containsExactly("增援审批");
        verify(data, never()).problems(any());
    }

    @Test
    @DisplayName("旧主修、已结束和未批准协作不计入在办，缺班与未回应分别列出且不提前标超时")
    void pending() {
        RepairAssignment old = assignment(order, 1, 2, false, false);
        RepairAssignment current = assignment(order, 2, 1, false, false);
        RepairAssignment invite = assignment(order, 3, 2, true, true);
        RepairAssignment ended = assignment(order, 4, 2, true, false);
        ended.end(now, "SHIFT_END");
        order.assign(current, "");
        when(data.assignments(any())).thenReturn(List.of(old, current, invite, ended));
        when(data.timers(any())).thenReturn(List.of(timer(RECEIPT_TIMEOUT, 1, 2, 0, -10), timer(RECEIPT_TIMEOUT, 2, 1, 0, 10)));
        var people = people();
        var results = collect(people);
        assertThat(results).extracting(Issue::type).containsExactlyInAnyOrder("UNANSWERED", "MISSING_SHIFT");
        assertThat(results).noneMatch(Issue::overdue);
        assertThat(people.snapshot().get(0).tasks()).hasSize(1);
        assertThat(people.snapshot().get(1).tasks()).isEmpty();
    }

    @Test
    @DisplayName("接单超时只显示一次，负责人取异常经办人，已承接的协作独立计入工作")
    void timeout() {
        RepairAssignment main = assignment(order, 1, 1, false, false);
        RepairAssignment helper = assignment(order, 2, 2, true, false);
        helper.accept(now);
        helper.start(now, false);
        order.assign(main, "");
        RepairException problem = RepairException.report("E", main, "TIMEOUT", null, now, 3L);
        setField(problem, "id", 5L);
        when(data.assignments(any())).thenReturn(List.of(main, helper));
        when(data.problems(any())).thenReturn(List.of(problem, problem));
        var people = people();
        var issues = collect(people);
        assertThat(issues.get(0).type()).isEqualTo("TIMEOUT");
        assertThat(issues.get(0).handlerId()).isEqualTo(3L);
        assertThat(issues.get(0).overdue()).isTrue();
        assertThat(issues).noneMatch(i -> "UNANSWERED".equals(i.type()));
        assertThat(issues).extracting(Issue::key).doesNotHaveDuplicates();
        assertThat(people.snapshot().get(1).state()).isEqualTo(WORKING);
    }

    @Test
    @DisplayName("待验收使用本轮本级时限，同级重查不冲掉已逾期事实，旧轮次与同编号异常不参与")
    void repeat() {
        order.transition(WAIT_CONFIRM, 2L, now.minusHours(2));
        order.escalate(3L);
        var old = timer(CONFIRM_TIMEOUT, 1, 2, 0, -40);
        old.finish(true, now.minusMinutes(40));
        var retry = timer(CONFIRM_TIMEOUT, 1, 3, 1, 15);
        var done = timer(CONFIRM_TIMEOUT, 1, 3, 1, -15);
        done.finish(true, now.minusMinutes(15));
        when(data.timers(any())).thenReturn(
                List.of(old, retry, timer(EXCEPTION_TIMEOUT, 1, 3, 2, -20), timer(CONFIRM_TIMEOUT, 2, 3, 4, -1)),
                List.of(old, done, retry));
        var first = collect(people()).get(0);
        assertThat(first.level()).isEqualTo(1);
        assertThat(first.deadline()).isEqualTo(now.plusMinutes(15));
        assertThat(first.overdue()).isFalse();
        assertThat(first.since()).isEqualTo(now.minusHours(2));
        assertThat(collect(people()).get(0).overdue()).isTrue();
    }

    @Test
    @DisplayName("领导授权到期后不再计入其待办，原有截止时间仍可追踪")
    void revokedHandler() {
        order.transition(WAIT_CONFIRM, 3L, now);
        when(data.timers(any())).thenReturn(List.of(timer(CONFIRM_TIMEOUT, 1, 3, 0, 12)));
        when(roster.needsReplacement(3L, 5L, HandlerSelection.CONFIRM, now)).thenReturn(true);
        var people = people();
        var issue = collect(people).get(0);
        assertThat(issue.handlerId()).isNull();
        assertThat(issue.handlerName()).isNull();
        assertThat(issue.deadline()).isEqualTo(now.plusMinutes(12));
        assertThat(people.snapshot().get(2).tasks()).isEmpty();
    }

    @Test
    @DisplayName("缺少排班的系统重查展示下一次触发时间，但不记作员工逾期")
    void missingRosterRetry() {
        RepairAssignment item = assignment(order, 1, 1, false, false);
        order.assign(item, "");
        when(data.assignments(any())).thenReturn(List.of(item));
        when(data.timers(any())).thenReturn(List.of(timer(MISSING_SHIFT, 1, 1, 0, 5)));
        var issue = collect(people()).stream().filter(i -> MISSING_SHIFT.equals(i.type())).findFirst().orElseThrow();
        assertThat(issue.deadline()).isEqualTo(now.plusMinutes(5));
        assertThat(issue.handlerId()).isNull();
        assertThat(issue.overdue()).isFalse();
    }

    @Test
    @DisplayName("无验收人时重查引用的派出人不成为经办人，终态不再展示")
    void unowned() {
        order.transition(WAIT_CONFIRM, null, now);
        when(data.timers(any())).thenReturn(List.of(timer(CONFIRM_TIMEOUT, 1, 3, 0, 0)));
        var issue = collect(people()).get(0);
        assertThat(issue.handlerId()).isNull();
        assertThat(issue.deadline()).isEqualTo(now);
        assertThat(issue.overdue()).isFalse();
        order.transition(SUCCESS, null, now);
        assertThat(collect(people())).isEmpty();
    }

    @Test
    @DisplayName("返工无人可派的交接保留上一轮已结束主修关联，不重复生成主单事项")
    void handover() {
        RepairAssignment main = assignment(order, 1, 1, false, false);
        main.end(now.minusHours(1), "REQUEST_CONFIRM");
        order.confirmRework(2);
        order.release();
        order.transition(WAIT_HANDOVER, 2L, now);
        var problem = RepairException.report("E", main, "HANDOVER", 3L, now, 2L);
        setField(problem, "id", 8L);
        when(data.assignments(any())).thenReturn(List.of(main));
        when(data.problems(any())).thenReturn(List.of(problem));
        var issues = collect(people());
        assertThat(issues).extracting(Issue::employeeName).containsExactly("员工1");
        assertThat(issues.get(0).type()).isEqualTo("HANDOVER");
    }

    private void manager() {
        when(scope.readable(any(), eq(5L))).thenReturn(shop);
        when(operators.current()).thenReturn(new OperatorContext(3L, "经理", "", "", 1L, 6L,
                Set.of(BizRole.PRODUCTION_MANAGER), "WEB", Set.of(100219L, 100112L, 100307L, 100208L)));
        List<Member> members = List.of(member(1), member(2));
        when(data.members(1L, 5L)).thenReturn(members);
    }

    private MonitorPeople people() {
        return new MonitorPeople(List.of(member(1), member(2), member(3)), List.of(), now);
    }

    private List<Issue> collect(MonitorPeople people) {
        List<Contact> names = List.of(contact(1), contact(2), contact(3));
        when(data.contacts(eq(1L), anySet())).thenReturn(names);
        return new MonitorRepairs(people, now, true, roster).collect(data, shop, List.of(order), List.of());
    }

    private Member member(long id) {
        Member member = mock(Member.class);
        when(member.getUserId()).thenReturn(id);
        when(member.getLabel()).thenReturn("员工" + id);
        when(member.getRoleId()).thenReturn(10005);
        return member;
    }

    private Contact contact(long id) {
        Contact contact = mock(Contact.class);
        when(contact.getUserId()).thenReturn(id);
        when(contact.getWorkshopId()).thenReturn(5L);
        when(contact.getLabel()).thenReturn("员工" + id);
        return contact;
    }

    private RepairOrder repair(String no, Long shopId) {
        return RepairOrder.dispatched(no, 1L, shopId, null, 1L, "A", "机台", null, "机台", "A", null,
                "停机", null, null, null, null, null, 1L, "", 3L, "", now);
    }

    private RepairAssignment assignment(RepairOrder order, long id, long worker, boolean helper, boolean approval) {
        RepairAssignment a = RepairAssignment.dispatch(order, (int) id, worker, helper, null, 3L, now, approval);
        setField(a, "id", id);
        return a;
    }

    private WorkflowDeadline timer(String type, long source, long recipient, int level, int minutes) {
        WorkflowDeadline timer = new WorkflowDeadline();
        timer.setBizNo("R1");
        timer.setTaskType(type);
        timer.setSourceId(source);
        timer.setRecipientId(recipient);
        timer.setEscalationLevel(level);
        timer.setTriggerAt(now.plusMinutes(minutes));
        return timer;
    }
}
