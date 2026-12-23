package com.scxd.gig.app.server.debug.service;

import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.catalog.entity.ProcessInfo;
import com.scxd.gig.catalog.entity.Product;
import com.scxd.gig.catalog.repository.ProcessInfoRepository;
import com.scxd.gig.catalog.repository.ProductProcessRepository;
import com.scxd.gig.catalog.repository.ProductRepository;
import com.scxd.gig.debug.command.DebugPublishCommand;
import com.scxd.gig.debug.command.DebugReadyOrderCommand;
import com.scxd.gig.debug.command.DebugReissueCommand;
import com.scxd.gig.debug.dto.DebugActionResult;
import com.scxd.gig.debug.entity.DebugDispatch;
import com.scxd.gig.debug.entity.DebugFeedback;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugPrepRecord;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.AssignType;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.debug.enums.PreparationStatus;
import com.scxd.gig.debug.enums.RoundReasonType;
import com.scxd.gig.debug.repository.DebugDefectRepository;
import com.scxd.gig.debug.repository.DebugDispatchRepository;
import com.scxd.gig.debug.repository.DebugFeedbackRepository;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.debug.repository.DebugPrepRecordRepository;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.debug.service.DebugOrderService;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.idempotency.entity.BizRequest;
import com.scxd.gig.idempotency.repository.BizRequestRepository;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.organization.entity.Machine;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.MachineRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.security.authorization.WorkOrderPermissions;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.util.TimeUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.OptimisticLockingFailureException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AppDebugDispatchTest {

    private static final String ACTION = "DEBUG_CREATE_AND_PUBLISH";
    private static final String LEGACY_PUBLISH = "DEBUG_PUBLISH";
    private static final String ORDER_NO = "WO-20261211-001";
    private static final String OPERATION_NO = "OP-000001";
    private static final long WORKSHOP_ID = 27L;
    private static final long DIRECTOR_ID = 8L;

    private final DebugOrderRepository orders = mock(DebugOrderRepository.class);
    private final DebugPrepRecordRepository preparations = mock(DebugPrepRecordRepository.class);
    private final DebugDispatchRepository dispatches = mock(DebugDispatchRepository.class);
    private final DebugFeedbackRepository feedbacks = mock(DebugFeedbackRepository.class);
    private final DebugRoundRepository rounds = mock(DebugRoundRepository.class);
    private final MachineRepository machines = mock(MachineRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final ProcessInfoRepository processes = mock(ProcessInfoRepository.class);
    private final ProductProcessRepository productProcesses = mock(ProductProcessRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final SequenceService sequence = mock(SequenceService.class);
    private final CurrentOperatorService current = mock(CurrentOperatorService.class);
    private final BizRequestRepository requests = mock(BizRequestRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final NotificationService notification = mock(NotificationService.class);
    private final DebugOrderService service = new DebugOrderService(orders, preparations, dispatches,
            feedbacks, rounds, mock(DebugDefectRepository.class), machines, products, processes, productProcesses,
            users, mock(AttachmentRepository.class), sequence, current, new IdempotencyService(requests, current), audit, notification);

    @BeforeEach
    void setupBusinessData() {
        OperatorContext director = new OperatorContext(DIRECTOR_ID, "director", "D8", "车间主任", 1L, WORKSHOP_ID,
                Set.of(BizRole.WORKSHOP_DIRECTOR), "APP", WorkOrderPermissions.CREATE_AND_PUBLISH_DEBUG);
        when(current.current()).thenReturn(director);
        when(requests.findReserved(anyString(), eq(ACTION)))
                .thenReturn(Optional.of(BizRequest.of("scoped-request-key", ACTION, DIRECTOR_ID, null)));

        Machine machine = new Machine();
        machine.setId(1L);
        machine.setFactoryId(1L);
        machine.setWorkshopId(WORKSHOP_ID);
        machine.setStatus(AssetStatus.ENABLED);
        machine.setCode("CNC-1");
        machine.setName("机台一");
        when(machines.findById(1L)).thenReturn(Optional.of(machine));
        Product product = new Product();
        product.setId(2L);
        product.setModel("产品一");
        product.setStatus(AssetStatus.ENABLED);
        when(products.findById(2L)).thenReturn(Optional.of(product));
        ProcessInfo process = new ProcessInfo();
        process.setId(3L);
        process.setName("工序一");
        process.setStatus(AssetStatus.ENABLED);
        when(processes.findById(3L)).thenReturn(Optional.of(process));
        when(productProcesses.existsByProductIdAndProcessId(2L, 3L)).thenReturn(true);

        when(orders.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(sequence.nextOrderNo()).thenReturn(ORDER_NO);
        when(audit.record(any())).thenAnswer(invocation -> BizEvent.of(OPERATION_NO, invocation.getArgument(0), director));
    }

    @Test
    @DisplayName("随机新单直接待接单，只留下完成准备、首次派发与首轮，重试返回首次结果")
    void persistsOnlyCompletedPreparationAndReturnsFirstRandomResultOnRetry() {
        configureCandidates(debugger(51L), debugger(52L));
        var initial = service.createReady(command(AssignType.RANDOM, null));

        var mainOrder = ArgumentCaptor.forClass(DebugOrder.class);
        var orderOfWrites = inOrder(requests, orders);
        orderOfWrites.verify(requests).reserve(anyString(), eq(ACTION), eq(DIRECTOR_ID), any());
        orderOfWrites.verify(requests).findReserved(anyString(), eq(ACTION));
        orderOfWrites.verify(orders).save(mainOrder.capture());
        assertThat(mainOrder.getValue().getStatus()).isEqualTo(DebugOrderStatus.WAIT_ACCEPT);
        assertThat(mainOrder.getValue().getFirstDispatchedAt()).isEqualTo(initial.occurredAt());
        assertThat(initial.currentAssigneeId()).isIn(51L, 52L);

        var prep = ArgumentCaptor.forClass(DebugPrepRecord.class);
        verify(preparations).save(prep.capture());
        assertThat(prep.getValue().getResult()).isEqualTo(PreparationStatus.COMPLETED);
        assertThat(prep.getValue().getItems()).isEqualTo("机台清扫,机台可作业,刀具,夹具,其他物品");
        var dispatch = ArgumentCaptor.forClass(DebugDispatch.class);
        verify(dispatches).save(dispatch.capture());
        assertThat(dispatch.getValue().getDispatchNo()).isEqualTo(1);
        assertThat(dispatch.getValue().getAssigneeId()).isEqualTo(initial.currentAssigneeId());
        assertThat(dispatch.getValue().getCandidateSnapshot()).contains("51|", "52|");
        var round = ArgumentCaptor.forClass(DebugRound.class);
        verify(rounds).findByOrderNoAndRoundNo(ORDER_NO, 1);
        verify(rounds).save(round.capture());
        assertThat(round.getValue().getReasonType()).isEqualTo(RoundReasonType.FIRST);
        var event = ArgumentCaptor.forClass(AuditCommand.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().action()).isEqualTo("CREATE_AND_PUBLISH");
        assertThat(event.getValue().previousState()).isNull();
        assertThat(event.getValue().nextState()).isEqualTo("WAIT_ACCEPT");

        // 工单已经办理后，原请求仍返回首次派发快照，无需重新检查或抽取候选。
        mainOrder.getValue().accept(DebugOrderStatus.DEBUGGING);
        assertThat(service.createReady(command(AssignType.RANDOM, null))).isEqualTo(initial);
        verify(sequence).nextOrderNo();
        verify(users).findEnabledByWorkshopAndRoleIds(WORKSHOP_ID, List.of(BizRole.DEBUGGER.getRoleId()));
        var notice = ArgumentCaptor.forClass(NotifyCommand.class);
        var todo = ArgumentCaptor.forClass(TodoCommand.class);
        verify(notification).notify(notice.capture());
        verify(notification).openTodo(todo.capture());
        assertThat(notice.getValue().recipientIds()).containsExactly(initial.currentAssigneeId());
        assertThat(todo.getValue().type()).isEqualTo(TodoType.DEBUG_ACCEPT);
        assertThat(todo.getValue().ownerId()).isEqualTo(initial.currentAssigneeId());
        verifyNoMoreInteractions(orders, preparations, dispatches, rounds, audit, notification);
    }

    @Test
    @DisplayName("未勾选其他物品时直接派发，准备记录仅包含四项必备条件")
    void savesOnlyConfirmedItemsWhenOtherItemsAreNotChecked() {
        configureCandidates(debugger(51L));
        service.createReady(new DebugReadyOrderCommand("four-items", 1L, 2L, 3L, null, null, null,
                null, false, AssignType.RANDOM, null));
        var prep = ArgumentCaptor.forClass(DebugPrepRecord.class);
        verify(preparations).save(prep.capture());
        assertThat(prep.getValue().getResult()).isEqualTo(PreparationStatus.COMPLETED);
        assertThat(prep.getValue().getItems()).isEqualTo("机台清扫,机台可作业,刀具,夹具");
        verify(dispatches).save(any());
    }

    @Test
    @DisplayName("指定同车间候选时只派发给选定人员")
    void assignsOnlyTheDesignatedCandidate() {
        configureCandidates(debugger(51L), debugger(52L));
        var result = service.createReady(command(AssignType.DESIGNATED, 52L));
        assertThat(result.currentAssigneeId()).isEqualTo(52L);
    }

    @Test
    @DisplayName("指定人员不在授权候选范围时不创建工单、历史或通知")
    void rejectsCandidateOutsideWorkshopBeforeWritingHistory() {
        configureCandidates(debugger(51L));

        assertThatThrownBy(() -> service.createReady(command(AssignType.DESIGNATED, 52L)))
                .isInstanceOf(ServiceException.class).hasMessageContaining("不在本车间合法候选范围");
        verifyNoInteractions(sequence, orders, preparations, dispatches, rounds, audit, notification);
    }

    @Test
    @DisplayName("产品未配置所选工序时在分配和写入前拒绝")
    void rejectsProcessOutsideProduct() {
        when(productProcesses.existsByProductIdAndProcessId(2L, 3L)).thenReturn(false);

        assertThatThrownBy(() -> service.createReady(command(AssignType.RANDOM, null)))
                .isInstanceOf(ServiceException.class).hasMessageContaining("不属于该产品");
        verifyNoInteractions(users, sequence, orders, preparations, dispatches, rounds, audit, notification);
    }

    @Test
    @DisplayName("已发布待准备单的旧请求键仍回放历史派发响应")
    void preservesLegacyPublishReplay() {
        DebugOrder order = existingOrder();
        order.confirmPreparation(PreparationStatus.COMPLETED);
        order.dispatch(1, 51L, "调试员51", TimeUtil.now());
        DebugActionResult committed = DebugActionResult.of(order, OPERATION_NO, order.getFirstDispatchedAt());
        order.accept(DebugOrderStatus.DEBUGGING);
        when(requests.findReserved("legacy-request", LEGACY_PUBLISH))
                .thenReturn(Optional.of(BizRequest.of("legacy-request", LEGACY_PUBLISH, DIRECTOR_ID, committed)));

        assertThat(service.publish(publishCommand())).isEqualTo(committed);

        var requestsInOrder = inOrder(requests);
        requestsInOrder.verify(requests).reserve(eq("legacy-request"), eq(LEGACY_PUBLISH), eq(DIRECTOR_ID), any());
        requestsInOrder.verify(requests).findReserved("legacy-request", LEGACY_PUBLISH);
        verify(orders).findByOrderNo(ORDER_NO);
        verifyNoMoreInteractions(orders);
        verifyNoInteractions(users, sequence, preparations, dispatches, rounds, audit, notification);
    }

    @Test
    @DisplayName("确认派发只勾一项时不能选人、写派发历史或发送消息")
    void rejectsPartialPreparationOnPublish() {
        existingOrder();
        when(requests.findReserved("legacy-request", LEGACY_PUBLISH))
                .thenReturn(Optional.of(BizRequest.of("legacy-request", LEGACY_PUBLISH, DIRECTOR_ID, null)));
        DebugPublishCommand command = new DebugPublishCommand("legacy-request", ORDER_NO, 0, List.of("夹具"),
                "已补齐夹具", "DESIGNATED", 51L, null);

        assertThatThrownBy(() -> service.publish(command)).isInstanceOf(ServiceException.class)
                .hasMessageContaining("机台清扫、机台可作业、刀具");
        verifyNoInteractions(users, preparations, dispatches, rounds, audit, notification);
    }

    @Test
    @DisplayName("反馈重派缺少夹具时，其他物品不能代替夹具，反馈仍待处理")
    void rejectsPartialPreparationOnReissue() {
        existingOrder();
        DebugFeedback feedback = DebugFeedback.of("F1", ORDER_NO, 1, 1, "夹具", "缺夹具", 51L, "调试员", null, OPERATION_NO);
        when(feedbacks.findByFeedbackNo("F1")).thenReturn(Optional.of(feedback));
        when(requests.findReserved("reissue", "DEBUG_REISSUE"))
                .thenReturn(Optional.of(BizRequest.of("reissue", "DEBUG_REISSUE", DIRECTOR_ID, null)));
        DebugReissueCommand command = new DebugReissueCommand("reissue", ORDER_NO, 0, "F1",
                List.of("机台清扫", "机台可作业", "刀具", "其他物品"), "已处理", "DESIGNATED", 51L, null);

        assertThatThrownBy(() -> service.reissue(command)).isInstanceOf(ServiceException.class)
                .hasMessageContaining("夹具");
        assertThat(feedback.getHandled()).isFalse();
        verifyNoInteractions(users, preparations, dispatches, rounds, audit, notification);
    }

    @Test
    @DisplayName("竞争发布同一待准备单时在写派发历史前报告主单版本冲突")
    void detectsPublishConflictBeforeWritingHistory() {
        DebugOrder order = existingOrder();
        configureCandidates(debugger(51L));
        when(requests.findReserved("legacy-request", LEGACY_PUBLISH))
                .thenReturn(Optional.of(BizRequest.of("legacy-request", LEGACY_PUBLISH, DIRECTOR_ID, null)));
        when(orders.saveAndFlush(order)).thenThrow(new OptimisticLockingFailureException("更新竞争"));

        assertThatThrownBy(() -> service.publish(publishCommand())).isInstanceOf(OptimisticLockingFailureException.class);

        var writes = inOrder(requests, orders);
        writes.verify(requests).reserve(eq("legacy-request"), eq(LEGACY_PUBLISH), eq(DIRECTOR_ID), any());
        writes.verify(requests).findReserved("legacy-request", LEGACY_PUBLISH);
        writes.verify(orders).saveAndFlush(order);
        verifyNoInteractions(preparations, dispatches, rounds, audit, notification);
    }

    private DebugOrder existingOrder() {
        DebugOrder order = DebugOrder.pendingPrep(ORDER_NO, 1L, WORKSHOP_ID, null, 1L, "CNC-1", "机台一",
                2L, "产品一", 3L, "工序一", null, null, null, DIRECTOR_ID);
        when(orders.findByOrderNo(ORDER_NO)).thenReturn(Optional.of(order));
        return order;
    }

    private DebugPublishCommand publishCommand() {
        return new DebugPublishCommand("legacy-request", ORDER_NO, 0, List.of("机台清扫", "机台可作业条件", "刀具", "夹具"), "已补齐夹具",
                "DESIGNATED", 51L, null);
    }

    private DebugReadyOrderCommand command(AssignType type, Long assigneeId) {
        return new DebugReadyOrderCommand("first-request", 1L, 2L, 3L, "程序说明", null, null, "全部已准备",
                true, type, assigneeId);
    }

    private void configureCandidates(UserInfo... candidates) {
        when(users.findEnabledByWorkshopAndRoleIds(WORKSHOP_ID, List.of(BizRole.DEBUGGER.getRoleId())))
                .thenReturn(List.of(candidates));
    }

    private UserInfo debugger(Long id) {
        UserInfo user = mock(UserInfo.class);
        when(user.getId()).thenReturn(id);
        when(user.displayLabel()).thenReturn("调试员" + id);
        return user;
    }
}
