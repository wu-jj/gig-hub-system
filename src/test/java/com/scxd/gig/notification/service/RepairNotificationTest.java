package com.scxd.gig.notification.service;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.workflow.service.RosterService;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import com.scxd.gig.notification.command.MessageReadCommand;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.entity.BizMessage;
import com.scxd.gig.notification.entity.BizTodo;
import com.scxd.gig.notification.enums.MessageType;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.repository.BizMessageRepository;
import com.scxd.gig.notification.repository.BizTodoRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** 核验维修提醒的收件人、消息回执和待办重开，防止已读替代业务办理。 */
@ExtendWith(MockitoExtension.class)
class RepairNotificationTest {
    @Mock private BizMessageRepository messages;
    @Mock private BizTodoRepository todos;
    @Mock private SequenceService sequence;
    @Mock private CurrentOperatorService current;
    @Mock private RepairOrderRepository repairs;
    @Mock private RosterService roster;
    @InjectMocks private NotificationService service;

    private OperatorContext director(Set<Long> permissions) {
        return new OperatorContext(3L, "director", null, "主任", 1L, 2L,
                Set.of(BizRole.WORKSHOP_DIRECTOR), "APP", permissions);
    }

    private void page(List<BizTodo> rows) {
        Specification<BizTodo> own = (root, query, builder) -> builder.equal(root.get("ownerId"), 3L);
        when(todos.toSpecification(3L, null)).thenReturn(own);
        when(todos.findAll(same(own), any(Pageable.class))).thenReturn(new PageImpl<>(rows));
    }

    @Test
    @DisplayName("一页只查一次本人待验收的报修时间，跨车间未命中、同单协调和失效待办不得带出日期")
    void confirmationDates() {
        var operator = director(Set.of(100503L, 100208L, 100204L));
        when(current.current()).thenReturn(operator);
        when(roster.manages(operator, 2L)).thenReturn(true);
        var closed = BizTodo.of("T4", 3L, TodoType.REPAIR_CONFIRM, AuditBusinessType.REPAIR, "R3");
        closed.close(TodoStatus.INVALID);
        page(List.of(BizTodo.of("T1", 3L, TodoType.REPAIR_CONFIRM, AuditBusinessType.REPAIR, "R1"),
                BizTodo.of("T2", 3L, TodoType.REPAIR_CONFIRM, AuditBusinessType.REPAIR, "R2"),
                BizTodo.of("T3", 3L, TodoType.REPAIR_COORDINATE, AuditBusinessType.REPAIR, "R1"), closed));
        var date = mock(RepairOrderRepository.ConfirmationDate.class);
        LocalDateTime reported = LocalDateTime.of(2026, 1, 1, 9, 0);
        when(date.getRepairNo()).thenReturn("R1");
        when(date.getDispatchedAt()).thenReturn(reported);
        when(repairs.findConfirmationDates(1L, 2L, 3L, Set.of("R1", "R2"))).thenReturn(List.of(date));
        var result = service.queryTodos(new Request<>(null, 1, 20));
        assertThat(result.getContent()).extracting(row -> row.repairDispatchedAt())
                .containsExactly(reported, null, null, null);
        verify(repairs).findConfirmationDates(1L, 2L, 3L, Set.of("R1", "R2"));
        verifyNoMoreInteractions(repairs);
    }

    @Test
    @DisplayName("详情权、验收权或本车间管理权被收回时保留待办但不查报修时间")
    void noDateAfterRevocation() {
        var former = director(Set.of(100503L, 100208L, 100204L));
        when(current.current()).thenReturn(director(Set.of(100503L, 100204L)),
                director(Set.of(100503L, 100208L)), former);
        when(roster.manages(former, 2L)).thenReturn(false);
        page(List.of(BizTodo.of("T1", 3L, TodoType.REPAIR_CONFIRM, AuditBusinessType.REPAIR, "R1")));
        for (int i = 0; i < 3; i++) {
            var result = service.queryTodos(new Request<>(null, 1, 20));
            assertThat(result.getContent()).singleElement().satisfies(row -> {
                assertThat(row.repairDispatchedAt()).isNull();
                assertThat(row.createdAt()).isNotNull();
            });
        }
        verifyNoInteractions(repairs);
    }

    @Test
    @DisplayName("同一升级事件合并重复收件人，重放只通知尚未登记的人")
    void skipExistingRecipients() {
        NotifyCommand escalation = NotifyCommand.builder().eventNo("E1").type(MessageType.REPAIR_ESCALATE)
                .recipientIds(List.of(2L, 2L, 8L, 8L)).title("维修验收待处理")
                .bizType(AuditBusinessType.REPAIR).bizNo("R1").roundNo(2).build();
        when(messages.existsByEventNoAndRecipientIdAndType("E1", 2L, MessageType.REPAIR_ESCALATE))
                .thenReturn(true);
        when(messages.existsByEventNoAndRecipientIdAndType("E1", 8L, MessageType.REPAIR_ESCALATE))
                .thenReturn(false, true);
        when(sequence.nextMessageNo()).thenReturn("M1");
        when(messages.saveAndFlush(any(BizMessage.class))).thenAnswer(call -> call.getArgument(0));
        assertThat(service.notify(escalation)).singleElement().satisfies(message -> {
            assertThat(message.getRecipientId()).isEqualTo(8L);
            assertThat(message.getEventNo()).isEqualTo("E1");
            assertThat(message.getBizNo()).isEqualTo("R1");
            assertThat(message.getRoundNo()).isEqualTo(2);
        });
        assertThat(service.notify(escalation)).isEmpty();
        verify(messages, times(2)).existsByEventNoAndRecipientIdAndType("E1", 8L, MessageType.REPAIR_ESCALATE);
        verify(messages).saveAndFlush(any(BizMessage.class));
        verify(sequence).nextMessageNo();
        verifyNoInteractions(todos);
    }

    @Test
    @DisplayName("维修员重复阅读派工消息只登记本人首次已读，不关闭接单待办")
    void readingIsNotAcceptance() {
        when(current.current()).thenReturn(new OperatorContext(3L, "worker", null, "维修员", 1L, 2L,
                Set.of(BizRole.REPAIRER), "APP", Set.of(100502L)));
        BizMessage message = BizMessage.of("M1", "E1", 3L, MessageType.REPAIR_DISPATCH,
                "待接单", null, AuditBusinessType.REPAIR, "R1", 1, null);
        MessageReadCommand command = new MessageReadCommand(List.of("M1", "M2"));
        when(messages.findByMessageNoInAndRecipientId(command.messageNos(), 3L)).thenReturn(List.of(message));
        service.read(command);
        LocalDateTime first = message.getReadAt();
        assertThat(first).isNotNull();
        service.read(command);
        assertThat(message.getReadAt()).isSameAs(first);
        verify(messages, times(2)).saveAll(List.of(message));
        verifyNoInteractions(todos, sequence);
    }

    @Test
    @DisplayName("交接关闭保留首次原因和时间，同一人员接回原单时只重开原待办一次")
    void reopenAfterHandover() {
        TodoCommand command = new TodoCommand(3L, TodoType.REPAIR_ACCEPT, AuditBusinessType.REPAIR, "R1");
        BizTodo todo = BizTodo.of("T1", 3L, command.type(), command.bizType(), command.bizNo());
        when(todos.findByOwnerIdAndTypeAndBizNo(3L, command.type(), "R1")).thenReturn(Optional.of(todo));
        when(todos.save(todo)).thenReturn(todo);
        service.closeTodo(3L, command.type(), "R1", TodoStatus.INVALID);
        LocalDateTime closed = todo.getClosedAt();
        assertThat(closed).isNotNull();
        service.closeTodo(3L, command.type(), "R1", TodoStatus.DONE);
        assertThat(todo.getClosedAt()).isSameAs(closed);
        assertThat(todo.getStatus()).isEqualTo(TodoStatus.INVALID);
        assertThat(service.openTodo(command)).isSameAs(todo);
        assertThat(service.openTodo(command)).isSameAs(todo);
        assertThat(todo.getStatus()).isEqualTo(TodoStatus.PENDING);
        assertThat(todo.getClosedAt()).isNull();
        assertThat(todo.getTodoNo()).isEqualTo("T1");
        verify(todos, never()).saveAndFlush(any());
        verifyNoInteractions(sequence, messages);
    }
}
