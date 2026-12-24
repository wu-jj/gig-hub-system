package com.scxd.gig.repair.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.purchase.service.PurchaseReceiverService;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.AssignType;
import com.scxd.gig.repair.enums.RepairObjectType;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairUrgency;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.workflow.service.DeadlineService;
import com.scxd.gig.workflow.service.RosterService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 关键业务证据与轮次的回归检查，不连接共享业务库。 */
@ExtendWith(MockitoExtension.class)
class RepairLifecycleTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 8, 0);
    @Mock private RepairOrderRepository orders;
    @Mock private RepairAssignmentService assignments;
    @Mock private RepairExceptionService problems;
    @Mock private RosterService roster;
    @Mock private DeadlineService deadlines;
    @Mock private NotificationService notifications;
    @Mock private PurchaseReceiverService receivers;
    @Mock private UserInfo worker;
    @InjectMocks private RepairLifecycleService lifecycle;

    static RepairOrder order() {
        return RepairOrder.dispatched("WO-1", 1L, 2L, RepairObjectType.EQUIPMENT, 7L, "M01", "机床",
                null, "机床", "M01", null, "异响", null, RepairUrgency.NORMAL, null, null,
                AssignType.DESIGNATED, 3L, "主修", 4L, "主任", NOW);
    }

    static RepairAssignment main(RepairOrder order) {
        RepairAssignment item = RepairAssignment.dispatch(order, 1, 3L, false, 90L, 4L, NOW, false);
        ReflectionTestUtils.setField(item, "id", 8L);
        order.assign(item, "主修");
        return item;
    }

    @Test
    @DisplayName("补齐经办人不算上报，之后超时转交上级才增加一次层级")
    void firstHandlerIsNotAnEscalation() {
        RepairOrder order = order();
        order.transition(RepairOrderStatus.WAIT_CONFIRM, null, NOW);
        order.escalate(8L);
        assertThat(order.getCurrentHandlerId()).isEqualTo(8L);
        assertThat(order.getEscalationLevel()).isZero();
        order.escalate(9L);
        assertThat(order.getEscalationLevel()).isOne();
    }

    @Test
    @DisplayName("确认接单一次写入本人回执，不提前记录开工时间")
    void acceptAndStartAreDistinct() {
        RepairOrder order = order();
        RepairAssignment item = main(order);
        when(assignments.main(order)).thenReturn(item);
        lifecycle.accept(order, 3L, NOW);
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.ACCEPTED);
        assertThat(item.getReceiptStatus()).isEqualTo("ACCEPTED");
        assertThat(item.getRespondedAt()).isEqualTo(NOW);
        assertThat(item.getStartedAt()).isNull();
        assertThatThrownBy(() -> item.accept(NOW.plusMinutes(1))).isInstanceOf(BusinessConflictException.class);
        item.start(NOW.plusMinutes(5), false);
        assertThat(item.getStartedAt()).isEqualTo(NOW.plusMinutes(5));
        verify(assignments).responded(item);
    }

    @Test
    @DisplayName("已承接未到岗不能再拒接，交接保留本人接单时间且不产生到岗时间")
    void handoverKeepsFirstReceipt() {
        RepairAssignment item = main(order());
        item.accept(NOW);
        assertThatThrownBy(() -> item.decline(NOW.plusMinutes(4))).isInstanceOf(BusinessConflictException.class);
        assertThat(item.getEndedAt()).isNull();
        assertThat(item.getStartedAt()).isNull();
        item.end(NOW.plusMinutes(4), "HANDOVER");
        assertThat(item.getRespondedAt()).isEqualTo(NOW);
        assertThat(item.getReceiptStatus()).isEqualTo("ACCEPTED");
        assertThat(item.getEndedAt()).isEqualTo(NOW.plusMinutes(4));
        assertThat(item.getEndReason()).isEqualTo("HANDOVER");
        assertThatThrownBy(() -> item.start(NOW.plusMinutes(6), false)).isInstanceOf(BusinessConflictException.class);
    }

    @Test
    @DisplayName("主任代记与系统任务都不能伪造本人应答")
    void proxyPreservesMissingReceipt() {
        RepairAssignment item = main(order());
        item.start(NOW, true);
        assertThat(item.getStatus()).isEqualTo("ACTIVE");
        assertThat(item.getReceiptStatus()).isEqualTo("PENDING");
        assertThat(item.getRespondedAt()).isNull();
        BizEvent system = BizEvent.of("OP-1", AuditCommand.builder().businessType(AuditBusinessType.REPAIR)
                .businessNo("WO-1").action("TIMEOUT").occurredAt(NOW).build(), null);
        assertThat(system.getOperatorId()).isNull();
        assertThat(system.getActionSource()).isEqualTo("SYSTEM");
    }

    @Test
    @DisplayName("协作批准前不能接单，审批后以实际派出时刻开始催办")
    void approvalControlsHelper() {
        RepairAssignment item = RepairAssignment.dispatch(order(), 2, 9L, true, 21L, 4L, NOW, true);
        assertThat(item.isEffective()).isFalse();
        assertThatThrownBy(() -> item.accept(NOW)).isInstanceOf(BusinessConflictException.class);
        item.approve(NOW.plusHours(1), 21L);
        item.accept(NOW.plusHours(1).plusMinutes(3));
        assertThat(item.getAssignedAt()).isEqualTo(NOW.plusHours(1));
        assertThatThrownBy(() -> item.approve(NOW.plusHours(2), 21L)).isInstanceOf(BusinessConflictException.class);
    }

    @Test
    @DisplayName("协助异常升级不覆盖原报告人和时间，处置后不能再写结论")
    void exceptionPreservesTrace() {
        RepairException issue = RepairException.report("E1", main(order()), "ASSIST", 3L, NOW, 4L);
        issue.escalate(5L);
        issue.resolve("RESUME", "现场需要协作", "已增派人员", 5L, NOW.plusMinutes(40), false);
        assertThat(issue.getReportedAt()).isEqualTo(NOW);
        assertThat(issue.getReportedBy()).isEqualTo(3L);
        assertThat(issue.getResolvedBy()).isEqualTo(5L);
        assertThatThrownBy(() -> issue.resolve("REASSIGN", "其他", null, 4L, NOW, false))
                .isInstanceOf(BusinessConflictException.class);
    }

    @Test
    @DisplayName("完成报工释放主修及协作批次，验收超时按原轮次计时，返工产生新批次")
    void reportAndReworkKeepOriginalOrder() {
        RepairOrder order = order();
        RepairAssignment item = main(order);
        when(assignments.history(order)).thenReturn(List.of(item));
        when(roster.confirmationLeader(3L, 2L, NOW)).thenReturn(4L);
        when(assignments.main(order)).thenReturn(item);
        when(assignments.availableForRework(order, NOW.plusMinutes(40))).thenReturn(worker);
        lifecycle.requestConfirmation(order, 3L, NOW);
        verify(assignments).end(item, NOW, "REQUEST_CONFIRM");
        verify(deadlines).escalation("WO-1", 1L, true, 4L, order.getWorkshopId(), NOW);
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.WAIT_CONFIRM);
        order.escalate(5L);
        assertThat(order.getStatusChangedAt()).isEqualTo(NOW);
        assertThat(order.getEscalationLevel()).isOne();
        lifecycle.confirm(order, false, 5L, NOW.plusMinutes(40));
        verify(deadlines).resolved("WO-1", 1L, true);
        verify(assignments).dispatch(order, worker, false, null, 5L, NOW.plusMinutes(40), true);
        assertThat(order.getRepairNo()).isEqualTo("WO-1");
        assertThat(order.getCurrentRoundNo()).isEqualTo(2);
        assertThat(order.getReworkCount()).isOne();
        assertThat(order.getEscalationLevel()).isZero();
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.REWORKING);
    }

    @Test
    @DisplayName("验收退回时原主修已调离，固化退回结果并将新一轮交接给主任")
    void unavailableEmployeeDoesNotBlockRework() {
        RepairOrder order = order();
        RepairAssignment item = main(order);
        item.end(NOW, "REQUEST_CONFIRM");
        order.transition(RepairOrderStatus.WAIT_CONFIRM, 4L, NOW);
        when(assignments.main(order)).thenReturn(item);
        RepairException issue = RepairException.report("E1", item, "HANDOVER", 4L, NOW, 7L);
        when(problems.report(item, "HANDOVER", 4L, 2L, NOW)).thenReturn(issue);
        assertThat(lifecycle.confirm(order, false, 4L, NOW)).isSameAs(issue);
        assertThat(order.getCurrentRoundNo()).isEqualTo(2);
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.WAIT_HANDOVER);
        assertThat(order.getCurrentHandlerId()).isEqualTo(7L);
        assertThat(order.getAssigneeId()).isNull();
        assertThat(item.getEndReason()).isEqualTo("REQUEST_CONFIRM");
    }
}
