package com.scxd.gig.workflow.service;

import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairExceptionRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.service.RepairWorkflowService;
import com.scxd.gig.repair.service.RepairHelperApprovalService;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.Supplier;

import static com.scxd.gig.workflow.service.DeadlineService.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** 模拟到期事务所见的最新主单，验证时间边界、异步重复扫描和跨批次隔离。 */
@ExtendWith(MockitoExtension.class)
class DeadlineExecutorTest {

    @Mock private DeadlineRepository tasks;
    @Mock private DeadlineService deadlines;
    @Mock private ShiftRepository shifts;
    @Mock private RosterService roster;
    @Mock private RepairOrderRepository orders;
    @Mock private RepairAssignmentRepository assignments;
    @Mock private RepairExceptionRepository exceptions;
    @Mock private UserRepository users;
    @Mock private RepairWorkflowService workflow;
    @Mock private RepairHelperApprovalService approvals;
    @Mock private AuditService audit;
    @Mock private NotificationService notifications;
    @Mock private RepairOrder order;
    @Mock private Supplier<LocalDateTime> clock;
    @InjectMocks private DeadlineExecutor executor;
    private final LocalDateTime due = LocalDateTime.of(2026, 12, 12, 8, 30);

    @Test
    @DisplayName("主任收权且无可接替人时暂存重查，不能把工单消息发给失效账号")
    void revokedAuthority() {
        WorkflowDeadline task = confirm();
        when(roster.needsReplacement(2L, 5L, 100204L, due)).thenReturn(true);
        when(roster.superior(eq(2L), eq(5L), eq(due), any(HandlerSelection.class))).thenReturn(null);
        when(roster.dutyLeader(isNull(), eq(5L), eq(due), any(HandlerSelection.class))).thenReturn(null);
        executor.execute(9L, "R1", () -> due);
        verify(order).clearHandler();
        assertThat(task.getStatus()).isEqualTo("RECHECKED");
        verify(notifications).closeTodo(2L, TodoType.REPAIR_CONFIRM, "R1", TodoStatus.INVALID);
        verify(notifications, never()).notify(any());
        verify(audit).recordSystem(any());
        verify(deadlines).schedule("R1", 1L, CONFIRM_TIMEOUT, 2L, 0, due.plusMinutes(5));
    }

    @Test
    @DisplayName("取到主单和任务锁后再计算当时有效的负责人及下一级时限")
    void clockAfterLocks() {
        WorkflowDeadline task = confirm();
        LocalDateTime acquired = due.plusMinutes(2);
        when(clock.get()).thenReturn(acquired);
        when(roster.superior(eq(2L), eq(5L), eq(acquired), any(HandlerSelection.class))).thenReturn(3L);
        when(deadlines.nextDeadline(5L, false, acquired)).thenReturn(acquired.plusMinutes(1));
        when(audit.recordSystem(any())).thenReturn(mock(BizEvent.class));
        executor.execute(9L, "R1", clock);
        var sequence = inOrder(orders, tasks, clock, roster);
        sequence.verify(orders).lockByRepairNo("R1");
        sequence.verify(tasks).lockTask(9L);
        sequence.verify(clock).get();
        sequence.verify(roster).needsReplacement(2L, 5L, 100204L, acquired);
        assertThat(task.getExecutedAt()).isEqualTo(acquired);
        verify(deadlines).schedule("R1", 1L, CONFIRM_TIMEOUT, 3L, 1, acquired.plusMinutes(1));
    }

    @Test
    @DisplayName("无负责人重查后由占位人本人接手，首次真正超时仍通知，后续同级复查不再通知")
    void sameRecipientAfterLookup() {
        WorkflowDeadline lookup = ready(CONFIRM_TIMEOUT, RepairOrderStatus.WAIT_CONFIRM);
        WorkflowDeadline assigned = confirmationAt(due.plusMinutes(5));
        WorkflowDeadline timeout = confirmationAt(due.plusMinutes(35));
        WorkflowDeadline repeat = confirmationAt(due.plusMinutes(65));
        when(tasks.lockTask(9L)).thenReturn(Optional.of(lookup), Optional.of(assigned),
                Optional.of(timeout), Optional.of(repeat));
        when(order.getRepairNo()).thenReturn("R1");
        when(order.getCurrentRoundNo()).thenReturn(1);
        when(order.getWorkshopId()).thenReturn(5L);
        when(order.getCurrentHandlerId()).thenReturn(null);
        when(roster.dutyLeader(isNull(), eq(5L), any(LocalDateTime.class), any(HandlerSelection.class)))
                .thenReturn(null, 2L);
        when(roster.superior(eq(2L), eq(5L), any(LocalDateTime.class), any(HandlerSelection.class)))
                .thenReturn(null);
        when(deadlines.nextDeadline(eq(5L), anyBoolean(), any(LocalDateTime.class)))
                .thenAnswer(call -> call.getArgument(2, LocalDateTime.class).plusMinutes(30));
        when(tasks.existsByBizTypeAndBizNoAndSourceIdAndTaskTypeAndRecipientIdAndEscalationLevelAndStatus(
                "REPAIR", "R1", 1L, CONFIRM_TIMEOUT, 2L, 0, "DONE"))
                .thenAnswer(call -> "DONE".equals(lookup.getStatus()) || "DONE".equals(assigned.getStatus())
                        || "DONE".equals(timeout.getStatus()));
        when(audit.recordSystem(any())).thenReturn(mock(BizEvent.class));
        executor.execute(9L, "R1", lookup::getTriggerAt);
        assertThat(lookup.getStatus()).isEqualTo("RECHECKED");
        verifyNoInteractions(notifications);
        executor.execute(9L, "R1", assigned::getTriggerAt);
        assertThat(assigned.getStatus()).isEqualTo("RECHECKED");
        verify(order).escalate(2L);
        verify(deadlines).schedule("R1", 1L, CONFIRM_TIMEOUT, 2L, 0, timeout.getTriggerAt());
        when(order.getCurrentHandlerId()).thenReturn(2L);
        executor.execute(9L, "R1", timeout::getTriggerAt);
        assertThat(timeout.getStatus()).isEqualTo("DONE");
        executor.execute(9L, "R1", repeat::getTriggerAt);
        verify(notifications).notify(argThat(command -> command.title().equals("处理已超时，仍待本人办理")));
        verify(notifications, times(2)).notify(any());
    }

    private WorkflowDeadline confirmationAt(LocalDateTime at) {
        WorkflowDeadline task = new WorkflowDeadline();
        task.setSourceId(1L);
        task.setBizNo("R1");
        task.setRecipientId(2L);
        task.setTaskType(CONFIRM_TIMEOUT);
        task.setTriggerAt(at);
        return task;
    }

    @Test
    @DisplayName("到期前一秒不可升级，到期只转交一次，重复扫描不能重复记账")
    void escalateOnce() {
        WorkflowDeadline task = confirm();
        when(deadlines.nextDeadline(5L, false, due)).thenReturn(due.plusMinutes(22));
        when(roster.superior(eq(2L), eq(5L), eq(due), any(HandlerSelection.class))).thenReturn(3L);
        when(audit.recordSystem(any())).thenReturn(mock(BizEvent.class));
        executor.execute(9L, "R1", () -> due.minusSeconds(1));
        assertThat(task.getStatus()).isEqualTo("PENDING");
        verifyNoInteractions(notifications);
        executor.execute(9L, "R1", () -> due);
        executor.execute(9L, "R1", () -> due.plusSeconds(10));
        assertThat(task.getStatus()).isEqualTo("DONE");
        verify(order).escalate(3L);
        verify(notifications).closeTodo(2L, TodoType.REPAIR_CONFIRM, "R1", TodoStatus.INVALID);
        verify(notifications).openTodo(new TodoCommand(3L, TodoType.REPAIR_CONFIRM, AuditBusinessType.REPAIR, "R1"));
        verify(notifications).notify(any());
        verify(deadlines).schedule("R1", 1L, CONFIRM_TIMEOUT, 3L, 1, due.plusMinutes(22));
    }

    @Test
    @DisplayName("补找到首位验收人时不升一级，按首次验收时限开始计时")
    void firstConfirmationAfterRetry() {
        when(order.getCurrentHandlerId()).thenReturn(null);
        ready(CONFIRM_TIMEOUT, RepairOrderStatus.WAIT_CONFIRM);
        when(order.getCurrentRoundNo()).thenReturn(1);
        when(order.getRepairNo()).thenReturn("R1");
        when(order.getWorkshopId()).thenReturn(5L);
        when(roster.dutyLeader(isNull(), eq(5L), eq(due), any(HandlerSelection.class))).thenReturn(3L);
        when(deadlines.nextDeadline(5L, true, due)).thenReturn(due.plusMinutes(41));
        when(audit.recordSystem(any())).thenReturn(mock(BizEvent.class));
        executor.execute(9L, "R1", () -> due);
        verify(order).escalate(3L);
        verify(deadlines).schedule("R1", 1L, CONFIRM_TIMEOUT, 3L, 0, due.plusMinutes(41));
    }

    @Test
    @DisplayName("未配上级时原待办保留，每半小时复查同级关系")
    void noSuperior() {
        when(deadlines.nextDeadline(5L, false, due)).thenReturn(due.plusMinutes(30));
        confirm();
        when(roster.superior(eq(2L), eq(5L), eq(due), any(HandlerSelection.class))).thenReturn(null);
        when(audit.recordSystem(any())).thenReturn(mock(BizEvent.class));
        executor.execute(9L, "R1", () -> due);
        verify(order, never()).escalate(any());
        verify(notifications, never()).closeTodo(any(), any(), any(), any());
        verify(deadlines).schedule("R1", 1L, CONFIRM_TIMEOUT, 2L, 0, due.plusMinutes(30));
    }

    @Test
    @DisplayName("班前临时派出的旧任务及开班后才补扫的旧任务均不再发班前催办")
    void obsoleteBeforeShiftTask() {
        LocalDateTime start = due.plusMinutes(5);
        WorkflowDeadline task = ready(BEFORE_SHIFT, RepairOrderStatus.WAIT_ACCEPT);
        when(order.getCurrentRoundNo()).thenReturn(1);
        when(order.getRepairNo()).thenReturn("R1");
        EmployeeShiftSchedule shift = new EmployeeShiftSchedule();
        shift.setStartAt(start);
        shift.setAttendanceStatus("NORMAL");
        shift.setEmployeeId(2L);
        when(shifts.findById(10L)).thenReturn(Optional.of(shift));
        when(deadlines.endOfDuty(shift)).thenReturn(start.plusHours(12));
        RepairAssignment late = RepairAssignment.dispatch(order, 1, 2L, true, 10L, 3L, due, false);
        RepairAssignment early = RepairAssignment.dispatch(order, 2, 2L, true, 10L, 3L, due.minusHours(2), false);
        when(assignments.findById(1L)).thenReturn(Optional.of(late), Optional.of(early));
        executor.execute(9L, "R1", () -> due);
        assertThat(task.getStatus()).isEqualTo("CANCELLED");
        task.setStatus("PENDING");
        task.setTriggerAt(start.minusMinutes(10));
        executor.execute(9L, "R1", () -> start);
        assertThat(task.getStatus()).isEqualTo("CANCELLED");
        verifyNoInteractions(users, notifications, audit);
    }

    @Test
    @DisplayName("补扫人员已不存在的旧增援申请，转入撤销与重新安排，重复扫描不重复办理")
    void obsoleteHelperInvitation() {
        WorkflowDeadline task = ready(EXCEPTION_TIMEOUT, RepairOrderStatus.REPAIRING);
        when(order.getRepairNo()).thenReturn("R1");
        when(order.getCurrentRoundNo()).thenReturn(1);
        RepairAssignment item = RepairAssignment.dispatch(order, 2, 6L, true, null, 3L, due, true);
        org.springframework.test.util.ReflectionTestUtils.setField(item, "id", 7L);
        RepairException issue = RepairException.report("E1", item, "HELPER_APPROVAL", 3L, due, 2L);
        when(exceptions.findById(1L)).thenReturn(Optional.of(issue));
        when(assignments.findById(7L)).thenReturn(Optional.of(item));
        executor.execute(9L, "R1", () -> due);
        executor.execute(9L, "R1", () -> due.plusMinutes(1));
        verify(approvals).invalidate(order, item, issue, due);
        verifyNoInteractions(notifications, roster);
        assertThat(task.getStatus()).isEqualTo("DONE");
    }

    @Test
    @DisplayName("已进入返工轮次，旧验收提醒作废")
    void priorRound() {
        WorkflowDeadline task = ready(CONFIRM_TIMEOUT, RepairOrderStatus.WAIT_CONFIRM);
        when(order.getCurrentRoundNo()).thenReturn(2);
        executor.execute(9L, "R1", () -> due);
        assertThat(task.getStatus()).isEqualTo("CANCELLED");
        verifyNoInteractions(notifications, workflow, audit, deadlines);
    }

    @Test
    @DisplayName("代记开工保留未收到回执，但超时任务不能再制造未回应异常")
    void noStaleTimeoutAfterProxy() {
        WorkflowDeadline task = ready(RECEIPT_TIMEOUT, RepairOrderStatus.REPAIRING);
        RepairAssignment item = mock(RepairAssignment.class);
        when(assignments.findById(1L)).thenReturn(Optional.of(item));
        when(item.isEffective()).thenReturn(true);
        when(item.getRepairNo()).thenReturn("R1");
        when(item.getEmployeeId()).thenReturn(2L);
        when(item.getId()).thenReturn(1L);
        when(item.getStatus()).thenReturn("ACTIVE");
        when(order.getRepairNo()).thenReturn("R1");
        when(order.getCurrentAssignmentId()).thenReturn(1L);
        executor.execute(9L, "R1", () -> due);
        assertThat(task.getStatus()).isEqualTo("CANCELLED");
        verifyNoInteractions(notifications, workflow, audit);
    }

    @Test
    @DisplayName("协作人异常升级不改变主修经办人")
    void helperException() {
        ready(EXCEPTION_TIMEOUT, RepairOrderStatus.REPAIRING);
        RepairException problem = mock(RepairException.class);
        RepairAssignment item = mock(RepairAssignment.class);
        when(exceptions.findById(1L)).thenReturn(Optional.of(problem));
        when(problem.isOpen()).thenReturn(true);
        when(problem.getRepairNo()).thenReturn("R1");
        when(problem.getAssignmentId()).thenReturn(7L);
        when(problem.getHandlerId()).thenReturn(2L);
        when(problem.getExceptionType()).thenReturn("DECLINE");
        when(assignments.findById(7L)).thenReturn(Optional.of(item));
        when(item.isHelper()).thenReturn(true);
        when(item.getRepairNo()).thenReturn("R1");
        when(order.getRepairNo()).thenReturn("R1");
        when(order.getWorkshopId()).thenReturn(5L);
        when(roster.superior(eq(2L), eq(5L), eq(due), any(HandlerSelection.class))).thenReturn(3L);
        when(audit.recordSystem(any())).thenReturn(mock(BizEvent.class));
        executor.execute(9L, "R1", () -> due);
        verify(problem).escalate(3L);
        verify(order, never()).escalate(any());
        verify(notifications).openTodo(new TodoCommand(3L, TodoType.REPAIR_COORDINATE, AuditBusinessType.REPAIR, "R1"));
    }

    private WorkflowDeadline confirm() {
        WorkflowDeadline task = ready(CONFIRM_TIMEOUT, RepairOrderStatus.WAIT_CONFIRM);
        when(order.getCurrentRoundNo()).thenReturn(1);
        lenient().when(order.getRepairNo()).thenReturn("R1");
        when(order.getWorkshopId()).thenReturn(5L);
        when(order.getCurrentHandlerId()).thenReturn(2L);
        return task;
    }

    private WorkflowDeadline ready(String type, RepairOrderStatus status) {
        WorkflowDeadline task = new WorkflowDeadline();
        task.setSourceId(1L);
        task.setBizNo("R1");
        task.setRecipientId(2L);
        task.setTaskType(type);
        task.setTriggerAt(due);
        when(orders.lockByRepairNo("R1")).thenReturn(Optional.of(order));
        when(tasks.lockTask(9L)).thenReturn(Optional.of(task));
        when(order.getStatus()).thenReturn(status);
        return task;
    }
}
