package com.scxd.gig.notification.service;

import com.scxd.gig.audit.enums.AuditBusinessType;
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
    @InjectMocks private NotificationService service;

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
