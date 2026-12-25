package com.scxd.gig.workflow.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.dto.AuditDTO;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.notification.repository.BizMessageRepository;
import com.scxd.gig.notification.repository.BizTodoRepository;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.AssignType;
import com.scxd.gig.repair.enums.RepairObjectType;
import com.scxd.gig.repair.enums.RepairUrgency;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairExceptionRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.service.RepairHelperApprovalService;
import com.scxd.gig.repair.service.RepairWorkflowService;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.support.InMemoryJpaTestConfig;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.entity.WorkflowRule;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.atomic.AtomicLong;

import static com.scxd.gig.audit.enums.AuditBusinessType.REPAIR;
import static com.scxd.gig.workflow.service.DeadlineService.MISSING_SHIFT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** 关闭定时扫描，实际提交派工事务，从原单审计和消息表两侧核对缺班提醒。 */
@SpringJUnitConfig({InMemoryJpaTestConfig.class, DeadlineService.class, DeadlineExecutor.class,
        DeadlineScheduler.class, AuditService.class, NotificationService.class})
@TestPropertySource(properties = "gig.workflow.scheduling-enabled=false")
@MockitoBean(types = {RepairExceptionRepository.class, UserRepository.class, RepairWorkflowService.class,
        RepairHelperApprovalService.class, BizTodoRepository.class, CurrentOperatorService.class})
class MissingShiftReminderTest {
    private static final AtomicLong NUMBERS = new AtomicLong();
    @Autowired private DeadlineService deadlines;
    @Autowired private DeadlineExecutor executor;
    @Autowired private DeadlineRepository tasks;
    @Autowired private RepairOrderRepository orders;
    @Autowired private RepairAssignmentRepository assignments;
    @Autowired private AuditService audit;
    @Autowired private BizMessageRepository messages;
    @Autowired private PlatformTransactionManager manager;
    @MockitoBean private RosterService roster;
    @MockitoBean private WorkflowRuleService rules;
    @MockitoBean private SequenceService sequence;

    @BeforeEach
    void prepare() {
        when(rules.effective(5L)).thenReturn(WorkflowRule.defaults(5L));
        when(sequence.nextOperationNo()).thenAnswer(call -> "OP-" + NUMBERS.incrementAndGet());
        when(sequence.nextMessageNo()).thenAnswer(call -> "MSG-" + NUMBERS.incrementAndGet());
        when(roster.dutyLeader(eq(7L), eq(5L), any())).thenReturn(8L);
    }

    @Test
    @DisplayName("派出即在原单留下与主任站内消息对应的流水，重扫和重复计时都不会再次通知")
    void sendOncePerAssignment() {
        String no = "WO-RT02-001";
        Long id = dispatch(no);
        var trace = audit.trace(REPAIR, no);
        assertThat(trace).extracting(AuditDTO::action).containsExactly("CREATE", MISSING_SHIFT);
        AuditDTO reminder = trace.get(1);
        assertThat(reminder.targetRecord()).isEqualTo(id.toString());
        assertThat(reminder.detail()).contains("补录排班", "接收人编号 8");
        assertThat(tasks.hasShiftReminder(no, id.toString())).isTrue();
        WorkflowDeadline sent = reminder(no, "DONE");
        executor.execute(sent.getId(), no, TimeUtil::now);
        var repeated = new TransactionTemplate(manager).execute(status ->
                deadlines.schedule(no, id, MISSING_SHIFT, 7L, 0, sent.getTriggerAt().plusMinutes(5)));
        executor.execute(repeated.getId(), no, repeated::getTriggerAt);
        assertThat(messages.findAll()).filteredOn(m -> no.equals(m.getBizNo())).singleElement().satisfies(message -> {
            assertThat(message.getEventNo()).isEqualTo(reminder.operationNo());
            assertThat(message.getRecipientId()).isEqualTo(8L);
        });
        assertThat(audit.trace(REPAIR, no)).hasSize(2);
        assertThat(tasks.findByBizTypeAndBizNoAndStatus("REPAIR", no, "PENDING"))
                .extracting(WorkflowDeadline::getTaskType).containsExactlyInAnyOrder("RECEIPT_REMINDER", "RECEIPT_TIMEOUT");
    }

    @Test
    @DisplayName("暂时没有负责人时只登记重查，员工已接单仍缺班，找到主任后才记一次提醒")
    void recheckAfterAcceptance() {
        when(roster.dutyLeader(eq(7L), eq(5L), any())).thenReturn(null, 8L);
        String no = "WO-RT02-002";
        Long id = dispatch(no);
        assertThat(audit.trace(REPAIR, no)).extracting(AuditDTO::action).containsExactly("CREATE");
        assertThat(tasks.hasShiftReminder(no, id.toString())).isFalse();
        var retry = reminder(no, "PENDING");
        assertThat(retry.getTriggerAt()).isEqualTo(reminder(no, "RECHECKED").getExecutedAt().withNano(0).plusMinutes(5));
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            assignments.findById(id).orElseThrow().accept(TimeUtil.now());
            orders.findByRepairNo(no).orElseThrow().accept(TimeUtil.now());
            deadlines.responded(id);
        });
        executor.execute(retry.getId(), no, retry::getTriggerAt);
        assertThat(audit.trace(REPAIR, no)).extracting(AuditDTO::action).containsExactly("CREATE", MISSING_SHIFT);
        assertThat(tasks.hasShiftReminder(no, id.toString())).isTrue();
    }

    @Test
    @DisplayName("写入站内消息失败时保留派工但不保留虚假流水，补扫可办结原任务")
    void rollbackUnsentReminder() {
        String no = "WO-RT02-003";
        when(sequence.nextMessageNo()).thenThrow(new IllegalStateException("消息写入失败")).thenReturn("MSG-RETRY");
        Long id = dispatch(no);
        assertThat(orders.findByRepairNo(no)).isPresent();
        assertThat(audit.trace(REPAIR, no)).extracting(AuditDTO::action).containsExactly("CREATE");
        assertThat(messages.findAll()).noneMatch(m -> no.equals(m.getBizNo()));
        WorkflowDeadline task = reminder(no, "PENDING");
        executor.execute(task.getId(), no, TimeUtil::now);
        assertThat(tasks.hasShiftReminder(no, id.toString())).isTrue();
        assertThat(audit.trace(REPAIR, no)).extracting(AuditDTO::action).containsExactly("CREATE", MISSING_SHIFT);
    }

    @Test
    @DisplayName("派工本身回滚时不触发提醒，也不留下待扫任务")
    void cancelDispatch() {
        String no = "WO-RT02-004";
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            dispatch(no);
            status.setRollbackOnly();
        });
        assertThat(orders.findByRepairNo(no)).isEmpty();
        assertThat(audit.trace(REPAIR, no)).isEmpty();
        assertThat(tasks.findByBizTypeAndBizNoAndStatus("REPAIR", no, "PENDING")).isEmpty();
        assertThat(messages.findAll()).noneMatch(m -> no.equals(m.getBizNo()));
    }

    @Test
    @DisplayName("同一工单的协作派次在审批生效后单独提醒，不能提前通知或被主修的流水抵消")
    void notifyApprovedHelperSeparately() {
        String no = "WO-RT02-005";
        dispatch(no);
        when(rules.effective(6L)).thenReturn(WorkflowRule.defaults(6L));
        when(roster.dutyLeader(eq(9L), eq(5L), any())).thenReturn(8L);
        var order = orders.findByRepairNo(no).orElseThrow();
        var helper = assignments.save(RepairAssignment.dispatch(order, 2, 9L, true, null, 8L, TimeUtil.now(), true));
        deadlines.assigned(helper, 6L, TimeUtil.now());
        assertThat(tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", helper.getId(), "PENDING")).isEmpty();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            var item = assignments.findById(helper.getId()).orElseThrow();
            item.approve(TimeUtil.now(), null);
            deadlines.assigned(item, 6L, item.getAssignedAt());
        });
        assertThat(tasks.hasShiftReminder(no, helper.getId().toString())).isTrue();
        assertThat(audit.trace(REPAIR, no)).extracting(AuditDTO::action)
                .containsExactly("CREATE", MISSING_SHIFT, MISSING_SHIFT);
    }

    private WorkflowDeadline reminder(String no, String state) {
        return tasks.findByBizTypeAndBizNoAndStatus("REPAIR", no, state).stream()
                .filter(task -> MISSING_SHIFT.equals(task.getTaskType())).findFirst().orElseThrow();
    }

    /** 保持首派的落库顺序，先登记派工及计时，再保存主单与派工事件。 */
    private Long dispatch(String no) {
        return new TransactionTemplate(manager).execute(status -> {
            var now = TimeUtil.now().withNano(0);
            var order = RepairOrder.dispatched(no, 1L, 5L, RepairObjectType.EQUIPMENT, 10L, "A01",
                    "机台", null, "机台", "A01", null, "异响", null, RepairUrgency.NORMAL,
                    null, null, AssignType.DESIGNATED, 7L, "维修员", 8L, "主任", now);
            var item = assignments.save(RepairAssignment.dispatch(order, 1, 7L, false, null, 8L, now, false));
            order.assign(item, "维修员");
            deadlines.assigned(item, 5L, now);
            orders.saveAndFlush(order);
            audit.recordSystem(AuditCommand.builder().businessType(REPAIR).businessNo(no)
                    .action("CREATE").occurredAt(now).build());
            return item.getId();
        });
    }
}
