package com.scxd.gig.repair.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.purchase.service.PurchaseReceiverService;
import com.scxd.gig.repair.command.RepairWorkflowCommand;
import com.scxd.gig.repair.dto.RepairActionResult;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 验证定时任务和人工办理的交汇点。 */
@ExtendWith(MockitoExtension.class)
class RepairWorkflowServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 20, 0);
    private final RepairOrder order = RepairLifecycleTest.order();
    private final RepairAssignment main = RepairLifecycleTest.main(order);
    private final OperatorContext director = new OperatorContext(4L, "director", null, "主任", 1L, 2L,
            Set.of(BizRole.WORKSHOP_DIRECTOR), "APP", Set.of(100211L));

    @Mock private RepairOrderRepository orders;
    @Mock private RepairAssignmentRepository assignmentRepository;
    @Mock private RepairAssignmentService assignments;
    @Mock private RepairExceptionService problems;
    @Mock private RepairWaitRecordRepository waits;
    @Mock private RepairWorkflowQueryService query;
    @Mock private PurchaseReceiverService receivers;
    @Mock private IdempotencyService idempotency;
    @Mock private CurrentOperatorService current;
    @Mock private UserInfo worker;
    @Mock private AuditService audit;
    @Mock private BizEvent event;
    @InjectMocks private RepairWorkflowService workflow;

    @Test
    @DisplayName("接单超时不自动改派，留存原主修并提交当班主任核实")
    void receiptTimeoutDoesNotFabricateAResponse() {
        timerSetup();
        RepairException issue = RepairException.report("E1", main, "TIMEOUT", null, NOW, 4L);
        when(problems.report(main, "TIMEOUT", null, 2L, NOW)).thenReturn(issue);
        when(audit.recordSystem(any())).thenReturn(event);
        workflow.timeout(8L, false, NOW);
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.WAIT_ACCEPT);
        assertThat(order.getCurrentHandlerId()).isEqualTo(4L);
        assertThat(order.getAssigneeId()).isEqualTo(3L);
        assertThat(main.getRespondedAt()).isNull();
        verifyNoInteractions(receivers);
        verify(audit, never()).record(any());
    }

    @Test
    @DisplayName("已应答后到达的旧提醒和改派后到达的旧下班任务不再触发")
    void staleTimerHasNoSideEffect() {
        timerSetup();
        main.accept(NOW);
        workflow.timeout(8L, false, NOW);
        order.release();
        workflow.timeout(8L, true, NOW);
        verifyNoInteractions(audit, receivers, problems);
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("实际下班释放主修与领料权限，交接待办转给下一位当班主任")
    void shiftEndReleasesOldWorker() {
        timerSetup();
        main.accept(NOW.minusHours(3));
        main.start(NOW.minusHours(2), false);
        order.transition(RepairOrderStatus.REPAIRING, null, NOW.minusHours(2));
        RepairException issue = RepairException.report("E1", main, "HANDOVER", null, NOW, 8L);
        when(problems.report(main, "HANDOVER", null, 2L, NOW)).thenReturn(issue);
        when(audit.recordSystem(any())).thenReturn(event);
        workflow.timeout(8L, true, NOW);
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.WAIT_HANDOVER);
        assertThat(order.getAssigneeId()).isNull();
        assertThat(order.getCurrentAssignmentId()).isNull();
        assertThat(order.getCurrentHandlerId()).isEqualTo(8L);
        verify(assignments).end(main, NOW, "HANDOVER");
        verify(receivers).transfer(eq(order), eq(null), eq(null), eq(NOW), any());
    }

    @Test
    @DisplayName("现场核实后代记开工，流水保留实际主修，本人回执仍未收到")
    void proxyStartRetainsRealParticipants() {
        actionSetup();
        when(query.view(order, director, false)).thenReturn(new RepairWorkflowQueryService.WorkflowView(
                List.of(), List.of(), List.of("PROXY_START"), "主任"));
        when(assignments.target(order, 3L, false)).thenReturn(worker);
        when(assignments.main(order)).thenReturn(main);
        when(audit.record(any())).thenReturn(event);
        workflow.action(proxyCommand(0));
        ArgumentCaptor<AuditCommand> auditRecord = ArgumentCaptor.forClass(AuditCommand.class);
        verify(audit).record(auditRecord.capture());
        assertThat(auditRecord.getValue().onBehalfOfId()).isEqualTo(3L);
        assertThat(auditRecord.getValue().actionSource()).isEqualTo("PROXY");
        assertThat(auditRecord.getValue().reason()).isEqualTo("现场核实已开工");
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.REPAIRING);
        assertThat(main.getRespondedAt()).isNull();
        assertThat(main.getStartedAt()).isNotNull();
    }

    @Test
    @DisplayName("离线旧请求先比对原业务版本，拒绝后不发消息、不写流水、不转领用权")
    void staleCommandStopsBeforeMutation() {
        actionSetup();
        assertThatThrownBy(() -> workflow.action(proxyCommand(4))).isInstanceOf(BusinessConflictException.class);
        verifyNoInteractions(assignments, problems, receivers, audit);
        verify(orders, never()).saveAndFlush(any());
    }

    private void timerSetup() {
        when(assignmentRepository.findById(8L)).thenReturn(Optional.of(main));
        when(orders.lockByRepairNo("WO-1")).thenReturn(Optional.of(order));
    }

    private void actionSetup() {
        when(current.current()).thenReturn(director);
        when(orders.lockByRepairNo("WO-1")).thenReturn(Optional.of(order));
        when(idempotency.executeReserved(eq("request"), eq("REPAIR_FLOW_PROXY_START"),
                eq(director), eq(RepairActionResult.class), any()))
                .thenAnswer(call -> call.<Supplier<RepairActionResult>>getArgument(4).get());
    }

    private RepairWorkflowCommand proxyCommand(int version) {
        return new RepairWorkflowCommand("request", "WO-1", version, "PROXY_START", "现场核实已开工",
                null, null, null);
    }
}
