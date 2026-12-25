package com.scxd.gig.workflow.service;

import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.dto.ShiftDTO;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.entity.WorkflowRule;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.scxd.gig.workflow.service.DeadlineService.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** 跨班派出、在岗派出、交接及待办撤销的时限回归。 */
class DeadlineServiceTest {

    private final DeadlineRepository tasks = mock(DeadlineRepository.class);
    private final ShiftRepository shifts = mock(ShiftRepository.class);
    private final WorkflowRuleService rules = mock(WorkflowRuleService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final DeadlineService service = new DeadlineService(tasks, shifts, rules, events);

    DeadlineServiceTest() {
        when(rules.effective(5L)).thenReturn(WorkflowRule.defaults(5L));
    }

    private final LocalDateTime start = LocalDateTime.of(2026, 12, 12, 8, 0);

    @Test
    @DisplayName("主任补录下一班后，待接单人员改按班次计算，已超时批次不重新起算")
    void addRosterAfterDispatch() {
        LocalDateTime now = TimeUtil.now().withNano(0);
        LocalDateTime tomorrow = now.plusDays(1);
        EmployeeShiftSchedule shift = shift(tomorrow, tomorrow.plusHours(8), "DAY");
        shift.setId(20L);
        RepairAssignment timely = item(now.minusMinutes(1), null);
        RepairAssignment overdue = item(now.minusMinutes(40), null);
        ReflectionTestUtils.setField(overdue, "id", 5L);
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 4L, "PENDING"))
                .thenReturn(List.of(receiptBy(now.plusMinutes(5))));
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 5L, "PENDING"))
                .thenReturn(List.of(receiptBy(now.minusMinutes(5))));
        when(tasks.awaitingRoster(7L, 5L)).thenReturn(List.of(timely, overdue));
        service.shiftChanged(shift, null);
        assertThat(timely.getScheduleId()).isEqualTo(20L);
        assertThat(overdue.getScheduleId()).isNull();
        assertThat(saved(5)).extracting(WorkflowDeadline::getTriggerAt)
                .contains(tomorrow.minusMinutes(10), tomorrow.plusMinutes(15), tomorrow.plusMinutes(30));
    }

    @Test
    @DisplayName("起班推迟时，已经到期但尚未补扫的接单上报原样保留，旧催办撤销")
    void preserveDueTimeoutWhenStartMoves() {
        LocalDateTime now = TimeUtil.now().withNano(0);
        EmployeeShiftSchedule shift = shift(now.plusHours(1), now.plusHours(9), "DAY");
        shift.setId(20L);
        ShiftDTO before = ShiftDTO.of(shift(now.minusHours(1), now.plusHours(8), "DAY"));
        RepairAssignment assignment = item(now.minusHours(2), 20L);
        WorkflowDeadline expired = receiptBy(now.minusMinutes(30));
        WorkflowDeadline reminder = task(RECEIPT_REMINDER);
        WorkflowDeadline oldEnd = task(SHIFT_END);
        when(tasks.affected(20L)).thenReturn(List.of(assignment));
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 4L, "PENDING"))
                .thenReturn(List.of(expired, reminder, oldEnd));
        service.shiftChanged(shift, before);
        assertThat(expired.getStatus()).isEqualTo("PENDING");
        assertThat(expired.getTriggerAt()).isEqualTo(now.minusMinutes(30));
        assertThat(reminder.getStatus()).isEqualTo("CANCELLED");
        assertThat(oldEnd.getStatus()).isEqualTo("CANCELLED");
        assertThat(saved(2)).extracting(WorkflowDeadline::getTaskType)
                .containsExactlyInAnyOrder(HANDOVER_REMINDER, SHIFT_END);
    }

    @Test
    @DisplayName("已生成异常的派工调整起班只重算交接，未到期的派工仍按新班次计时")
    void noNewReceiptAfterEscalation() {
        LocalDateTime now = TimeUtil.now().withNano(0);
        LocalDateTime later = now.plusHours(1);
        EmployeeShiftSchedule shift = shift(later, later.plusHours(8), "DAY");
        shift.setId(20L);
        ShiftDTO before = ShiftDTO.of(shift(now.minusHours(1), now.plusHours(7), "DAY"));
        RepairAssignment overdue = item(now.minusHours(2), 20L);
        RepairAssignment open = item(now.minusMinutes(5), 20L);
        ReflectionTestUtils.setField(open, "id", 5L);
        WorkflowDeadline escalation = task(EXCEPTION_TIMEOUT);
        WorkflowDeadline reported = receiptBy(now.minusMinutes(30));
        reported.finish(true, now.minusMinutes(30));
        WorkflowDeadline receipt = receiptBy(now.plusMinutes(25));
        when(tasks.affected(20L)).thenReturn(List.of(overdue, open));
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 4L, "PENDING")).thenReturn(List.of(escalation));
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 4L, "DONE")).thenReturn(List.of(reported));
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 5L, "PENDING")).thenReturn(List.of(receipt));
        service.shiftChanged(shift, before);
        assertThat(escalation.getStatus()).isEqualTo("PENDING");
        assertThat(receipt.getStatus()).isEqualTo("CANCELLED");
        List<WorkflowDeadline> created = saved(7);
        assertThat(created).filteredOn(d -> d.getSourceId().equals(4L)).extracting(WorkflowDeadline::getTaskType)
                .containsExactlyInAnyOrder(HANDOVER_REMINDER, SHIFT_END);
        assertThat(created).filteredOn(d -> d.getSourceId().equals(5L)).extracting(WorkflowDeadline::getTriggerAt)
                .contains(later.minusMinutes(10), later.plusMinutes(15), later.plusMinutes(30));
    }

    @Test
    @DisplayName("释放任务执行前撤回调班，原计时仅被撤销时恢复员工接单时限")
    void restoreBeforeRelease() {
        LocalDateTime later = TimeUtil.now().withNano(0).plusHours(1);
        EmployeeShiftSchedule shift = shift(later, later.plusHours(8), "DAY");
        shift.setId(20L);
        EmployeeShiftSchedule leave = shift(later, later.plusHours(8), "DAY");
        leave.setAttendanceStatus("LEAVE");
        RepairAssignment pending = item(later.minusHours(2), 20L);
        WorkflowDeadline release = task(SHIFT_END);
        when(tasks.affected(20L)).thenReturn(List.of(pending));
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 4L, "PENDING")).thenReturn(List.of(release));
        service.shiftChanged(shift, ShiftDTO.of(leave));
        assertThat(release.getStatus()).isEqualTo("CANCELLED");
        assertThat(saved(5)).extracting(WorkflowDeadline::getTriggerAt)
                .contains(later.minusMinutes(10), later.plusMinutes(15), later.plusMinutes(30));
    }

    @Test
    @DisplayName("加班由两小时缩短为一小时，原派工结束时间提前，接单时限不受影响")
    void shortenOvertime() {
        LocalDateTime base = TimeUtil.now().plusDays(3).withNano(0);
        LocalDateTime end = base.plusHours(12);
        EmployeeShiftSchedule shift = shift(base, end, "DAY");
        EmployeeShiftSchedule overtime = shift(end, end.plusHours(1), "OVERTIME");
        overtime.setId(21L);
        ShiftDTO before = ShiftDTO.of(shift(end, end.plusHours(2), "OVERTIME"));
        RepairAssignment item = item(base, 20L);
        when(tasks.beforeOvertime(7L, 5L, end)).thenReturn(List.of(item));
        when(shifts.findById(20L)).thenReturn(Optional.of(shift));
        when(shifts.future(7L, 5L, end)).thenReturn(List.of(overtime));
        WorkflowDeadline old = task(SHIFT_END);
        old.setTriggerAt(end.plusHours(2));
        WorkflowDeadline receipt = task(RECEIPT_TIMEOUT);
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 4L, "PENDING"))
                .thenReturn(List.of(old, receipt));
        service.shiftChanged(overtime, before);
        assertThat(old.getStatus()).isEqualTo("CANCELLED");
        assertThat(receipt.getStatus()).isEqualTo("PENDING");
        assertThat(saved(2)).extracting(WorkflowDeadline::getTriggerAt)
                .containsOnly(end.plusMinutes(45), end.plusHours(1));
    }

    @Test
    @DisplayName("班前十分钟整或临近开班才派单，不补发班前提醒，催办与升级仍以开班时间为准")
    void lateDispatchSkipsHistoricalReminder() {
        EmployeeShiftSchedule shift = shift(start, start.plusHours(12), "DAY");
        when(shifts.findById(20L)).thenReturn(Optional.of(shift));
        for (int minutes : List.of(10, 5, 1)) {
            LocalDateTime now = start.minusMinutes(minutes);
            service.assigned(item(now, 20L), 5L, now);
        }
        List<WorkflowDeadline> created = saved(12);
        assertThat(created).extracting(WorkflowDeadline::getTaskType).doesNotContain(BEFORE_SHIFT);
        assertThat(created).filteredOn(task -> RECEIPT_REMINDER.equals(task.getTaskType()))
                .hasSize(3).extracting(WorkflowDeadline::getTriggerAt).containsOnly(start.plusMinutes(15));
        assertThat(created).filteredOn(task -> RECEIPT_TIMEOUT.equals(task.getTaskType()))
                .hasSize(3).extracting(WorkflowDeadline::getTriggerAt).containsOnly(start.plusMinutes(30));
    }

    @Test
    @DisplayName("夜班派给次日白班，按白班时间提醒和升级")
    void nextDay() {
        EmployeeShiftSchedule shift = shift(start, start.plusHours(12), "DAY");
        when(shifts.findById(20L)).thenReturn(Optional.of(shift));
        LocalDateTime now = start.minusHours(10);
        service.assigned(item(now, 20L), 5L, now);
        assertThat(saved(5)).extracting(WorkflowDeadline::getTriggerAt).containsExactlyInAnyOrder(
                start.minusMinutes(10), start.plusMinutes(15), start.plusMinutes(30),
                start.plusHours(12).minusMinutes(15), start.plusHours(12));
    }

    @Test
    @DisplayName("在岗临时派工从派出时刻计时，连续加班才延后交接")
    void overtime() {
        LocalDateTime now = start.plusHours(2);
        LocalDateTime end = start.plusHours(12);
        when(shifts.findById(20L)).thenReturn(Optional.of(shift(start, end, "DAY")));
        when(shifts.future(7L, 5L, end)).thenReturn(List.of(shift(end, end.plusHours(1), "OVERTIME"),
                shift(end.plusHours(2), end.plusHours(3), "OVERTIME")));
        service.assigned(item(now, 20L), 5L, now);
        assertThat(saved(4)).extracting(WorkflowDeadline::getTriggerAt).containsExactlyInAnyOrder(
                now.plusMinutes(15), now.plusMinutes(30), end.plusMinutes(45), end.plusHours(1));
    }

    @Test
    @DisplayName("未排班保留派出及两次时限，另告知主任缺少班次")
    void noShift() {
        when(tasks.save(any(WorkflowDeadline.class))).thenAnswer(call -> {
            WorkflowDeadline task = call.getArgument(0);
            task.setId(11L);
            return task;
        });
        service.assigned(item(start, null), 5L, start);
        verify(events).publishEvent(new MissingShiftReminder(11L, "R1"));
        assertThat(saved(3)).extracting(WorkflowDeadline::getTaskType)
                .containsExactlyInAnyOrder(MISSING_SHIFT, RECEIPT_REMINDER, RECEIPT_TIMEOUT);
    }

    @Test
    @DisplayName("代记开工不补写本人回执，也不催促已开工人员接单")
    void proxy() {
        RepairAssignment item = item(start, 20L);
        item.start(start, true);
        when(shifts.findById(20L)).thenReturn(Optional.of(shift(start, start.plusHours(8), "DAY")));
        service.assigned(item, 5L, start);
        assertThat(item.getReceiptStatus()).isEqualTo("PENDING");
        assertThat(saved(2)).extracting(WorkflowDeadline::getTaskType)
                .containsExactlyInAnyOrder(SHIFT_END, HANDOVER_REMINDER);
    }

    @Test
    @DisplayName("同号的派工、异常和轮次互不影响，回执不取消下班交接")
    void separateSourceKinds() {
        WorkflowDeadline receipt = task(RECEIPT_TIMEOUT);
        WorkflowDeadline handover = task(SHIFT_END);
        WorkflowDeadline exception = task(EXCEPTION_TIMEOUT);
        WorkflowDeadline confirm = task(CONFIRM_TIMEOUT);
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 4L, "PENDING"))
                .thenReturn(List.of(receipt, handover, exception, confirm));
        service.responded(4L);
        assertThat(receipt.getStatus()).isEqualTo("CANCELLED");
        assertThat(handover.getStatus()).isEqualTo("PENDING");
        service.ended(4L);
        assertThat(handover.getStatus()).isEqualTo("CANCELLED");
        assertThat(exception.getStatus()).isEqualTo("PENDING");
        assertThat(confirm.getStatus()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("验收时限精确到数据库秒，重复登记不重发")
    void deduplication() {
        WorkflowDeadline done = task(CONFIRM_TIMEOUT);
        done.finish(true, start);
        when(tasks.existing("R1", 1L, CONFIRM_TIMEOUT, 3L, 0, start.plusMinutes(30)))
                .thenReturn(Optional.of(done));
        service.escalation("R1", 1L, true, 3L, 5L, start.withNano(1000));
        verify(tasks, never()).save(any());
    }

    @Test
    @DisplayName("改规则只影响新建计时，旧派工催办和超时仍以原登记时间为准")
    void customRuleOnlyForNewTimers() {
        LocalDateTime end = start.plusHours(8);
        LocalDateTime sent = start.minusHours(1);
        when(shifts.findById(20L)).thenReturn(Optional.of(shift(start, end, "DAY")));
        RepairAssignment prior = item(sent, 20L);
        service.assigned(prior, 5L, sent);
        WorkflowDeadline original = saved(5).stream().filter(t -> RECEIPT_TIMEOUT.equals(t.getTaskType()))
                .findFirst().orElseThrow();
        when(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", 4L, "PENDING")).thenReturn(List.of(original));
        WorkflowRule rule = WorkflowRule.defaults(5L);
        rule.change(12, 6, 21, 42, 17, 25, 3L, sent);
        when(rules.effective(5L)).thenReturn(rule);
        assertThat(service.receiptOpen(prior, start.plusMinutes(29))).isTrue();
        assertThat(service.receiptOpen(prior, start.plusMinutes(30))).isFalse();
        service.assigned(item(sent, 20L), 5L, sent);
        service.escalation("R1", 2L, true, 3L, 5L, start);
        service.escalation("R1", 5L, false, 4L, 5L, start);
        assertThat(saved(12).subList(5, 12)).extracting(WorkflowDeadline::getTriggerAt).containsExactlyInAnyOrder(
                start.minusMinutes(12), start.plusMinutes(6), start.plusMinutes(21), end.minusMinutes(25),
                end, start.plusMinutes(42), start.plusMinutes(17));
    }

    private WorkflowDeadline receiptBy(LocalDateTime deadline) {
        WorkflowDeadline receipt = task(RECEIPT_TIMEOUT);
        receipt.setTriggerAt(deadline);
        receipt.setRecipientId(7L);
        receipt.setBizNo("R1");
        return receipt;
    }

    private WorkflowDeadline task(String type) {
        WorkflowDeadline task = new WorkflowDeadline();
        task.setTaskType(type);
        return task;
    }

    private RepairAssignment item(LocalDateTime now, Long shiftId) {
        RepairOrder order = mock(RepairOrder.class);
        when(order.getCurrentRoundNo()).thenReturn(1);
        when(order.getRepairNo()).thenReturn("R1");
        RepairAssignment item = RepairAssignment.dispatch(order, 1, 7L, false, shiftId, 2L, now, false);
        ReflectionTestUtils.setField(item, "id", 4L);
        return item;
    }

    private EmployeeShiftSchedule shift(LocalDateTime start, LocalDateTime end, String type) {
        EmployeeShiftSchedule shift = new EmployeeShiftSchedule();
        shift.setEmployeeId(7L);
        shift.setWorkshopId(5L);
        shift.setStartAt(start);
        shift.setEndAt(end);
        shift.setShiftType(type);
        shift.setAttendanceStatus("NORMAL");
        return shift;
    }

    private List<WorkflowDeadline> saved(int count) {
        ArgumentCaptor<WorkflowDeadline> captor = ArgumentCaptor.forClass(WorkflowDeadline.class);
        verify(tasks, times(count)).save(captor.capture());
        return captor.getAllValues();
    }
}
