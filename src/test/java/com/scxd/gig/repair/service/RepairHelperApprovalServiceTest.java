package com.scxd.gig.repair.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.MessageType;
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
import com.scxd.gig.security.authentication.user.domain.UserDutyChanged;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.workflow.service.DeadlineService;
import com.scxd.gig.workflow.service.RosterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RepairHelperApprovalServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 8, 0);
    @Mock private UserRepository users;
    @Mock private RepairOrderRepository orders;
    @Mock private RepairAssignmentRepository assignments;
    @Mock private RepairExceptionRepository exceptions;
    @Mock private RosterService roster;
    @Mock private DeadlineService deadlines;
    @Mock private NotificationService notifications;
    @Mock private AuditService audit;
    private RepairHelperApprovalService approvals;
    private final RepairOrder order = RepairLifecycleTest.order();
    private final List<RepairException> history = new ArrayList<>();
    private RepairAssignment helper;
    private RepairException request;

    @BeforeEach
    void setUp() {
        RepairExceptionService problems = new RepairExceptionService(exceptions, roster, deadlines, notifications);
        approvals = new RepairHelperApprovalService(users, orders, assignments, problems, audit);
        RepairLifecycleTest.main(order);
        helper = invite(2, 9L);
        request = history.get(0);
    }

    private RepairAssignment invite(int number, Long employee) {
        RepairAssignment item = RepairAssignment.dispatch(order, number, employee, true, null, 4L, NOW, true);
        ReflectionTestUtils.setField(item, "id", 10L + number);
        RepairException issue = RepairException.report("E" + number, item, "HELPER_APPROVAL", 4L, NOW, 7L);
        ReflectionTestUtils.setField(issue, "id", 20L + number);
        history.add(issue);
        return item;
    }

    private void pendingApproval() {
        when(assignments.pendingApprovalOrders(9L)).thenReturn(List.of("WO-1"));
        when(orders.lockByRepairNo("WO-1")).thenReturn(Optional.of(order));
        when(assignments.lockPendingApprovals("WO-1", 9L)).thenReturn(List.of(helper));
        when(exceptions.findByRepairNoOrderByReportedAtAscIdAsc("WO-1")).thenReturn(history);
        when(exceptions.save(any(RepairException.class))).thenAnswer(call -> {
            RepairException followUp = call.getArgument(0);
            ReflectionTestUtils.setField(followUp, "id", 30L);
            history.add(followUp);
            return followUp;
        });
        when(audit.recordSystem(any(AuditCommand.class))).thenAnswer(call ->
                BizEvent.of("OP-1", call.getArgument(0), null));
    }

    @Test
    @DisplayName("协作人调至第三车间撤销原审批并通知申请人，重复事件和补扫不重复处理")
    void moveCancelsOnlyOnce() {
        pendingApproval();
        UserDutyChanged change = new UserDutyChanged(9L, true);
        approvals.onDutyChanged(change);
        approvals.onDutyChanged(change);
        approvals.invalidate(order, helper, request, NOW.plusDays(1));

        assertThat(helper.getStatus()).isEqualTo("ENDED");
        assertThat(helper.getEndReason()).isEqualTo("HELPER_INVALID");
        assertThat(helper.getRespondedAt()).isNull();
        assertThat(request.getStatus()).isEqualTo("CANCELLED");
        assertThat(request.getResolvedBy()).isNull();
        assertThat(request.getVerifiedReason()).isNull();
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.WAIT_ACCEPT);
        assertThat(order.getCurrentAssignmentId()).isEqualTo(8L);
        assertThat(order.getAssigneeId()).isEqualTo(3L);
        assertThat(history).hasSize(2);
        verify(deadlines).resolved("WO-1", 22L, false);
        verify(notifications).closeTodo(7L, TodoType.REPAIR_HELPER_APPROVAL, "WO-1", TodoStatus.INVALID);
        verify(orders).saveAndFlush(order);
        verify(audit).recordSystem(argThat(command -> "HELPER_INVALID".equals(command.action())
                && "12".equals(command.targetRecord())));
        verifyFollowUp(4L);
    }

    @Test
    @DisplayName("协作人停用时保留同一审批人的另一项申请，原申请人失权后转交原车间值班主任")
    void keepsSharedTodoAndReplacesFormerApplicant() {
        invite(3, 10L);
        pendingApproval();
        UserInfo disabled = mock(UserInfo.class);
        when(users.findById(9L)).thenReturn(Optional.of(disabled));
        when(disabled.isEnabled()).thenReturn(false);
        when(roster.needsReplacement(eq(4L), eq(2L), eq(100211L), any())).thenReturn(true);
        when(roster.dutyLeader(isNull(), eq(2L), any())).thenReturn(6L);

        approvals.onDutyChanged(new UserDutyChanged(9L, false));

        assertThat(request.isOpen()).isFalse();
        assertThat(history.get(1).isOpen()).isTrue();
        verify(notifications, never()).closeTodo(any(), any(), any(), any());
        verify(deadlines, never()).resolved("WO-1", 23L, false);
        verifyFollowUp(6L);
    }

    @Test
    @DisplayName("审批先完成时补扫不结束已生效的协作")
    void approvedInvitationIsUntouched() {
        helper.approve(NOW.plusMinutes(5), null);
        approvals.invalidate(order, helper, request, NOW.plusMinutes(6));
        assertThat(helper.isEffective()).isTrue();
        verifyNoInteractions(orders, exceptions, deadlines, notifications, audit);
    }

    private void verifyFollowUp(Long handler) {
        RepairException followUp = history.get(history.size() - 1);
        assertThat(followUp.getExceptionType()).isEqualTo("HELPER_INVALID");
        assertThat(followUp.getAssignmentId()).isEqualTo(helper.getId());
        assertThat(followUp.getHandlerId()).isEqualTo(handler);
        assertThat(followUp.isOpen()).isTrue();
        verify(deadlines).escalation("WO-1", 30L, false, handler, order.getWorkshopId(), followUp.getReportedAt());
        verify(notifications).openTodo(new TodoCommand(handler, TodoType.REPAIR_COORDINATE,
                AuditBusinessType.REPAIR, "WO-1"));
        ArgumentCaptor<NotifyCommand> notice = ArgumentCaptor.forClass(NotifyCommand.class);
        verify(notifications).notify(notice.capture());
        assertThat(notice.getValue().recipientIds()).containsExactly(handler);
        assertThat(notice.getValue().eventNo()).isEqualTo("OP-1");
        assertThat(notice.getValue().type()).isEqualTo(MessageType.REPAIR_COORDINATE);
    }
}
