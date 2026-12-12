package com.scxd.gig.repair.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.idempotency.entity.BizRequest;
import com.scxd.gig.idempotency.repository.BizRequestRepository;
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
import org.springframework.test.util.ReflectionTestUtils;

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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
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

    @Test
    @DisplayName("代记先失败再成功，弱网重放只返回同一流水，另一主任不得读取原结果")
    void proxyRetryUsesFirstSuccessfulSnapshot() {
        // 用真实幂等登记和结果序列化串联动作。事务回滚与唯一键竞争需由数据库联合验收。
        BizRequestRepository requests = mock(BizRequestRepository.class);
        BizRequest record = BizRequest.of("request", "REPAIR_FLOW_PROXY_START", director.userId(), null);
        when(requests.findReserved("request", "REPAIR_FLOW_PROXY_START")).thenReturn(Optional.of(record));
        ReflectionTestUtils.setField(workflow, "idempotency", new IdempotencyService(requests, current));
        when(current.current()).thenReturn(director);
        when(orders.lockByRepairNo("WO-1")).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> workflow.action(proxyCommand(4))).isInstanceOf(BusinessConflictException.class);
        assertThat(record.getResultJson()).isNull();
        verifyNoInteractions(assignments, problems, receivers, audit);

        when(query.view(order, director, false)).thenReturn(new RepairWorkflowQueryService.WorkflowView(
                List.of(), List.of(), List.of("PROXY_START"), "主任"));
        when(assignments.target(order, 3L, false)).thenReturn(worker);
        when(assignments.main(order)).thenReturn(main);
        when(audit.record(any())).thenReturn(event);
        when(event.getOperationNo()).thenReturn("OP-1");
        RepairActionResult first = workflow.action(proxyCommand(0));
        assertThat(first.operationNo()).isEqualTo("OP-1");
        assertThat(record.getBusinessNo()).isEqualTo("WO-1");
        assertThat(workflow.action(proxyCommand(0))).isEqualTo(first).isNotSameAs(first);
        assertThat(main.getRespondedAt()).isNull();
        assertThat(main.getStartedAt()).isEqualTo(first.occurredAt());

        OperatorContext other = new OperatorContext(7L, "other", null, "接班主任", 1L, 2L,
                Set.of(BizRole.WORKSHOP_DIRECTOR), "APP", Set.of(100211L));
        when(current.current()).thenReturn(other);
        assertThatThrownBy(() -> workflow.action(proxyCommand(0))).isInstanceOf(ServiceException.class)
                .hasMessageContaining("请求标识已被使用");
        verify(requests, times(3)).reserve(eq("request"), eq("REPAIR_FLOW_PROXY_START"), eq(4L), any());
        verify(requests).reserve(eq("request"), eq("REPAIR_FLOW_PROXY_START"), eq(7L), any());
        verify(orders, times(2)).lockByRepairNo("WO-1");
        verify(orders).saveAndFlush(order);
        verify(assignments).responded(main);
        verify(audit).record(any());
    }

    @Test
    @DisplayName("夜班协作人次日下班只结束本人批次，重复扫描不影响继续在岗的主修")
    void helperLeavesAfterMidnight() {
        LocalDateTime end = NOW.plusHours(12);
        main.accept(NOW);
        main.start(NOW, false);
        order.transition(RepairOrderStatus.REPAIRING, null, NOW);
        RepairAssignment helper = RepairAssignment.dispatch(order, 2, 6L, true, 91L, 4L, NOW, false);
        ReflectionTestUtils.setField(helper, "id", 9L);
        helper.accept(NOW);
        helper.start(NOW, false);
        when(assignmentRepository.findById(9L)).thenReturn(Optional.of(helper));
        when(orders.lockByRepairNo("WO-1")).thenReturn(Optional.of(order));
        when(audit.recordSystem(any())).thenReturn(event);
        var deadlines = mock(com.scxd.gig.workflow.service.DeadlineService.class);
        var notifications = mock(com.scxd.gig.notification.service.NotificationService.class);
        ReflectionTestUtils.setField(workflow, "assignments",
                new RepairAssignmentService(assignmentRepository, null, null, deadlines, notifications));

        workflow.timeout(9L, true, end);
        workflow.timeout(9L, true, end.plusMinutes(1));

        assertThat(helper.getEndedAt()).isEqualTo(end);
        assertThat(helper.getEndReason()).isEqualTo("SHIFT_END");
        assertThat(main.isEffective()).isTrue();
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.REPAIRING);
        assertThat(order.getCurrentAssignmentId()).isEqualTo(8L);
        assertThat(order.getAssigneeId()).isEqualTo(3L);
        verify(deadlines).ended(9L);
        verify(problems).resolveFor(eq(order), eq(9L), eq("SHIFT_END"), any(), eq(null), eq(end), eq(true));
        verify(orders).saveAndFlush(order);
        verify(audit).recordSystem(any());
        verifyNoInteractions(receivers);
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
