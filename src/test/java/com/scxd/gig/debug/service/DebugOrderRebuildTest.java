package com.scxd.gig.debug.service;

import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.repository.BizEventRepository;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.catalog.entity.ProcessInfo;
import com.scxd.gig.catalog.entity.Product;
import com.scxd.gig.catalog.repository.ProcessInfoRepository;
import com.scxd.gig.catalog.repository.ProductProcessRepository;
import com.scxd.gig.catalog.repository.ProductRepository;
import com.scxd.gig.debug.command.DebugOrderCreateCommand;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugPrepRecord;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.debug.repository.DebugDefectRepository;
import com.scxd.gig.debug.repository.DebugDispatchRepository;
import com.scxd.gig.debug.repository.DebugFeedbackRepository;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.debug.repository.DebugPrepRecordRepository;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.idempotency.entity.BizRequest;
import com.scxd.gig.idempotency.repository.BizRequestRepository;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.organization.entity.Machine;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.MachineRepository;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.util.JsonUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.scxd.gig.audit.enums.AuditBusinessType.DEBUG;
import static com.scxd.gig.security.authorization.BizRole.WORKSHOP_DIRECTOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 通过真实的幂等与审计服务核对作废重建的作用域、写入顺序和双向关联。 */
class DebugOrderRebuildTest {

    private static final String SOURCE = "WO-20261222-004";
    private static final String NEW = "WO-20261222-012";
    private static final LocalDateTime VOID_AT = LocalDateTime.of(2026, 12, 22, 10, 0);
    private final DebugOrderRepository orders = mock(DebugOrderRepository.class);
    private final DebugPrepRecordRepository preparations = mock(DebugPrepRecordRepository.class);
    private final DebugDispatchRepository dispatches = mock(DebugDispatchRepository.class);
    private final DebugRoundRepository rounds = mock(DebugRoundRepository.class);
    private final MachineRepository machines = mock(MachineRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final ProcessInfoRepository processes = mock(ProcessInfoRepository.class);
    private final ProductProcessRepository links = mock(ProductProcessRepository.class);
    private final SequenceService numbers = mock(SequenceService.class);
    private final CurrentOperatorService current = mock(CurrentOperatorService.class);
    private final BizRequestRepository requests = mock(BizRequestRepository.class);
    private final BizEventRepository events = mock(BizEventRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final DebugOrderService service = new DebugOrderService(orders, preparations, dispatches,
            mock(DebugFeedbackRepository.class), rounds, mock(DebugDefectRepository.class), machines, products,
            processes, links, mock(UserRepository.class), mock(AttachmentRepository.class), numbers, current,
            new IdempotencyService(requests, current), new AuditService(events, numbers, current), notifications);
    private final DebugOrder source = order(SOURCE);

    @BeforeEach
    void prepare() {
        when(current.current()).thenReturn(operator(8L, 2L, WORKSHOP_DIRECTOR, Set.of(100101L)));
        source.voidOrder("工序错选", 7L, VOID_AT);
        when(orders.findByOrderNoAndWorkshopId(SOURCE, 2L)).thenReturn(Optional.of(source));
        Map<String, BizRequest> reserved = new HashMap<>();
        when(requests.findReserved(anyString(), anyString())).thenAnswer(call -> {
            String key = call.getArgument(0);
            String action = call.getArgument(1);
            return Optional.of(reserved.computeIfAbsent(key, ignored ->
                    BizRequest.of(key, action, current.current().userId(), null)));
        });
        Machine machine = new Machine();
        machine.setId(1L);
        machine.setFactoryId(1L);
        machine.setWorkshopId(2L);
        machine.setStatus(AssetStatus.ENABLED);
        machine.setCode("B03");
        when(machines.findById(1L)).thenReturn(Optional.of(machine));
        Product product = new Product();
        product.setId(2L);
        product.setModel("MX-210B");
        product.setStatus(AssetStatus.ENABLED);
        when(products.findById(2L)).thenReturn(Optional.of(product));
        ProcessInfo process = new ProcessInfo();
        process.setId(3L);
        process.setName("精车");
        process.setStatus(AssetStatus.ENABLED);
        when(processes.findById(3L)).thenReturn(Optional.of(process));
        when(links.existsByProductIdAndProcessId(2L, 3L)).thenReturn(true);
        when(numbers.nextOrderNo()).thenReturn(NEW);
        when(numbers.nextOperationNo()).thenReturn("OP-000001", "OP-000002");
        when(orders.save(any())).thenAnswer(call -> call.getArgument(0));
        when(events.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    @DisplayName("铣槽作废单另存为精车待准备，双侧审计同人同时，原单不变，重复请求不重复建单")
    void rebuildAndRetry() {
        var command = command("retry", SOURCE, 0);
        var result = service.create(command);
        assertThat(service.create(command)).isEqualTo(result);
        assertThat(result.orderNo()).isEqualTo(NEW);
        assertThat(result.status()).isEqualTo("PENDING_PREP");
        assertThat(result.operationNo()).isEqualTo("OP-000002");
        var saved = ArgumentCaptor.forClass(DebugOrder.class);
        var writes = inOrder(orders, events, numbers);
        writes.verify(orders).findByOrderNoAndWorkshopId(SOURCE, 2L);
        writes.verify(events).findFirstByBusinessTypeAndBusinessNoAndAction(DEBUG, SOURCE, "REBUILD");
        writes.verify(numbers).nextOrderNo();
        writes.verify(orders).save(saved.capture());
        assertThat(saved.getValue().getProcessName()).isEqualTo("精车");
        assertThat(saved.getValue().getFirstDispatchedAt()).isNull();
        assertThat(source.getStatus()).isEqualTo(DebugOrderStatus.VOIDED);
        assertThat(source.getProcessName()).isEqualTo("铣槽");
        assertThat(source.getVoidBy()).isEqualTo(7L);
        assertThat(source.getVoidAt()).isEqualTo(VOID_AT);
        assertThat(source.getBusinessVersion()).isZero();
        var history = ArgumentCaptor.forClass(BizEvent.class);
        verify(events, times(2)).save(history.capture());
        assertThat(history.getAllValues()).allSatisfy(row -> {
            assertThat(row.getBusinessType()).isEqualTo(DEBUG);
            assertThat(row.getOperatorId()).isEqualTo(8L);
            assertThat(row.getOccurredAt()).isEqualTo(result.occurredAt());
            assertThat(row.getReason()).isEqualTo("工序错选");
            assertThat(row.getRequestId()).isEqualTo("retry");
        });
        BizEvent original = history.getAllValues().get(0);
        assertThat(original.getBusinessNo()).isEqualTo(SOURCE);
        assertThat(original.getAction()).isEqualTo("REBUILD");
        assertThat(original.getNewBizNo()).isEqualTo(NEW);
        BizEvent created = history.getAllValues().get(1);
        assertThat(created.getBusinessNo()).isEqualTo(NEW);
        assertThat(created.getAction()).isEqualTo("CREATE_FROM_VOID");
        assertThat(created.getTargetRecord()).isEqualTo(SOURCE);
        var prep = ArgumentCaptor.forClass(DebugPrepRecord.class);
        verify(preparations).save(prep.capture());
        assertThat(prep.getValue().getDescription()).isEqualTo("补齐刀具");
        var legacy = DebugPreparation.toDTO(prep.getValue());
        assertThat(legacy.preparedItems()).isNull();
        assertThat(legacy.items()).isEqualTo("刀具");
        assertThat(prep.getValue().getOperationNo()).isEqualTo(result.operationNo());
        verify(notifications).openTodo(new TodoCommand(8L, TodoType.DEBUG_PREP, DEBUG, NEW));
        verifyNoMoreInteractions(notifications);
        verifyNoInteractions(dispatches, rounds);
    }

    @Test
    @DisplayName("新建和作废重建均先暂存已备项，自定义名称可含逗号，不能反向写成缺项")
    void saveCheckedItems() {
        service.create(new DebugOrderCreateCommand("new", 1L, 2L, 3L, null, null,
                List.of("机台清扫", " 夹具 ", "夹具", "量规,A型"), "待补刀具", null, null, null, null));
        service.create(new DebugOrderCreateCommand("rebuild", 1L, 2L, 3L, null, null,
                List.of("机台清扫", "机台可作业", "刀具", "夹具"), "待主任确认", null, null, SOURCE, 0));
        var saved = ArgumentCaptor.forClass(DebugPrepRecord.class);
        verify(preparations, times(2)).save(saved.capture());
        var first = DebugPreparation.toDTO(saved.getAllValues().get(0));
        assertThat(first.result()).isEqualTo("UNFINISHED");
        assertThat(first.preparedItems()).containsExactly("机台清扫", "夹具", "量规,A型");
        assertThat(first.items()).isEqualTo("机台可作业,刀具");
        var rebuilt = DebugPreparation.toDTO(saved.getAllValues().get(1));
        assertThat(rebuilt.result()).isEqualTo("UNFINISHED");
        assertThat(rebuilt.preparedItems()).containsExactly("机台清扫", "机台可作业", "刀具", "夹具");
        assertThat(rebuilt.items()).isEmpty();
        verifyNoInteractions(dispatches, rounds);
    }

    @Test
    @DisplayName("同一请求不得同时传已准备项目和历史缺项，空的已备清单仍可保存待准备")
    void rejectConflictingSemantics() {
        assertThatThrownBy(() -> service.create(new DebugOrderCreateCommand("both", 1L, 2L, 3L, null, List.of("刀具"),
                List.of("刀具"), "待确认", null, null, null, null))).isInstanceOf(ServiceException.class);
        service.create(new DebugOrderCreateCommand("none", 1L, 2L, 3L, null, null,
                List.of(), "尚未准备", null, null, null, null));
        var saved = ArgumentCaptor.forClass(DebugPrepRecord.class);
        verify(preparations).save(saved.capture());
        var dto = DebugPreparation.toDTO(saved.getValue());
        assertThat(dto.preparedItems()).isEmpty();
        assertThat(dto.items()).isEqualTo("机台清扫,机台可作业,刀具,夹具");
    }

    @Test
    @DisplayName("另一个请求等到原单锁后读到已提交的关联流水，换号、换主任均不能重复重建")
    void anotherRequestCannotRebuild() {
        service.create(command("first", SOURCE, 0));
        when(events.findFirstByBusinessTypeAndBusinessNoAndAction(DEBUG, SOURCE, "REBUILD"))
                .thenReturn(Optional.of(mock(BizEvent.class)));
        assertThatThrownBy(() -> service.create(command("second", SOURCE, 0)))
                .isInstanceOf(BusinessConflictException.class).hasMessageContaining("已关联重建");
        when(current.current()).thenReturn(operator(9L, 2L, WORKSHOP_DIRECTOR, Set.of(100101L)));
        assertThatThrownBy(() -> service.create(command("first", SOURCE, 0)))
                .isInstanceOf(BusinessConflictException.class).hasMessageContaining("已关联重建");
        verify(numbers).nextOrderNo();
        verify(orders).save(any());
        verify(events, times(2)).save(any());
    }

    @Test
    @DisplayName("同一主任使用相同请求号重建不同原单时，各自返回对应的新单")
    void requestsAreScopedToSource() {
        DebugOrder other = order("WO-20261222-005");
        other.voidOrder("重新选择工序", 7L, VOID_AT);
        when(orders.findByOrderNoAndWorkshopId(other.getOrderNo(), 2L)).thenReturn(Optional.of(other));
        when(numbers.nextOrderNo()).thenReturn(NEW, "WO-20261222-013");
        assertThat(service.create(command("same", SOURCE, 0)).orderNo()).isEqualTo(NEW);
        assertThat(service.create(command("same", other.getOrderNo(), 0)).orderNo()).isEqualTo("WO-20261222-013");
        verify(numbers, times(2)).nextOrderNo();
    }

    @Test
    @DisplayName("超级管理员兼任主任时也不能以历史作废单重建")
    void administratorIsReadOnly() {
        when(current.current()).thenReturn(new OperatorContext(8L, "director", "D8", "车间主任", 1L, 2L,
                Set.of(BizRole.ADMIN, WORKSHOP_DIRECTOR), "WEB", Set.of(100101L)));
        assertThatThrownBy(() -> service.create(command("req", SOURCE, 0)))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(orders, requests, events, numbers, notifications);
    }

    @Test
    @DisplayName("车间、角色或建单权限不符，不能读取重建结果或分配单号")
    void scopeAndPermission() {
        var command = command("req", SOURCE, 0);
        when(current.current()).thenReturn(operator(8L, 3L, WORKSHOP_DIRECTOR, Set.of(100101L)),
                operator(8L, 2L, BizRole.DEBUGGER, Set.of(100101L)), operator(8L, 2L, WORKSHOP_DIRECTOR, Set.of()));
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> service.create(command)).isInstanceOf(ForbiddenException.class);
        }
        verify(orders).findByOrderNoAndWorkshopId(SOURCE, 3L);
        verifyNoInteractions(requests, events, numbers, notifications);
    }

    @Test
    @DisplayName("来源参数要成对提供，版本过期、未作废或缺少原作废原因均拒绝")
    void invalidSource() {
        assertThatThrownBy(() -> service.create(command("req", SOURCE, null))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.create(command("req", null, 0))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.create(command("req", " ", 0))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.create(command("req", SOURCE, 1))).isInstanceOf(BusinessConflictException.class);
        DebugOrder pending = order(SOURCE);
        when(orders.findByOrderNoAndWorkshopId(SOURCE, 2L)).thenReturn(Optional.of(pending));
        assertThatThrownBy(() -> service.create(command("req", SOURCE, 0))).isInstanceOf(BusinessConflictException.class);
        pending.voidOrder(" ", 7L, VOID_AT);
        assertThatThrownBy(() -> service.create(command("req", SOURCE, 0))).isInstanceOf(ServiceException.class);
        verifyNoInteractions(requests, events, numbers, notifications);
    }

    @Test
    @DisplayName("新选工序必须属于产品，校验失败不产生新单或关联事件")
    void invalidProcess() {
        when(links.existsByProductIdAndProcessId(2L, 3L)).thenReturn(false);
        assertThatThrownBy(() -> service.create(command("req", SOURCE, 0)))
                .isInstanceOf(ServiceException.class).hasMessageContaining("不属于");
        verifyNoInteractions(numbers, preparations, notifications);
        verify(events, never()).save(any());
    }

    @Test
    @DisplayName("旧版请求不带来源字段，保留普通创建的请求键、动作和准备说明")
    void legacyCreate() throws Exception {
        DebugOrderCreateCommand command = JsonUtil.readType("""
                {"requestId":"legacy","machineId":1,"productId":2,"processId":3,
                 "preparationItems":["刀具"],"preparationDescription":"补齐刀具"}
                """, DebugOrderCreateCommand.class);
        service.create(command);
        verify(requests).findReserved("legacy", "DEBUG_CREATE");
        var history = ArgumentCaptor.forClass(BizEvent.class);
        verify(events).save(history.capture());
        assertThat(history.getValue().getAction()).isEqualTo("CREATE");
        assertThat(history.getValue().getReason()).isEqualTo("补齐刀具");
        assertThat(history.getValue().getTargetRecord()).isNull();
        verify(orders, never()).findByOrderNoAndWorkshopId(any(), any());
    }

    private DebugOrderCreateCommand command(String request, String sourceNo, Integer version) {
        return new DebugOrderCreateCommand(request, 1L, 2L, 3L, null, List.of("刀具"), null, "补齐刀具",
                null, null, sourceNo, version);
    }

    private OperatorContext operator(Long id, Long workshop, BizRole role, Set<Long> permissions) {
        return new OperatorContext(id, "director", "D8", "车间主任", 1L, workshop, Set.of(role), "WEB", permissions);
    }

    private DebugOrder order(String no) {
        return DebugOrder.pendingPrep(no, 1L, 2L, 3L, 1L, "B03", "机台", 2L, "MX-210B",
                4L, "铣槽", null, null, null, 7L);
    }
}
