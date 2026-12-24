package com.scxd.gig.repair.service;

import com.scxd.gig.attachment.access.AttachmentAccessService;
import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.attachment.service.AttachmentService;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.repair.access.RepairAttachmentHandler;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.entity.RepairWaitRecord;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairRoundReasonType;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.storage.ObjectStorage;
import com.scxd.gig.storage.StoredObject;
import com.scxd.gig.workflow.service.RosterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 维修附件按原单、轮次、现场角色和当前状态共同校验。 */
@ExtendWith(MockitoExtension.class)
class RepairAttachmentHandlerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 8, 0);
    private static final OperatorContext WORKER = new OperatorContext(3L, "worker", null, "主修", 1L, 2L,
            Set.of(BizRole.REPAIRER), "APP", Set.of(100401L, 100210L));
    private static final OperatorContext DIRECTOR = new OperatorContext(4L, "director", null, "主任", 1L, 2L,
            Set.of(BizRole.WORKSHOP_DIRECTOR), "WEB", Set.of(100401L, 100201L, 100204L));

    @Mock private RepairOrderRepository orders;
    @Mock private RepairRoundRepository rounds;
    @Mock private RepairWaitRecordRepository waits;
    @Mock private RepairAssignmentRepository assignments;
    @Mock private AuditService audit;
    @Mock private BizEvent event;
    @Mock private AttachmentRepository attachments;
    @Mock private RosterService roster;
    @Mock private Attachment original;
    @Mock private ObjectStorage storage;
    @Mock private SequenceService numbers;
    @Mock private CurrentOperatorService current;
    @Mock private AttachmentAccessService access;
    @Mock private ObjectProvider<AttachmentBizHandler> handlers;
    private final RepairOrder order = RepairLifecycleTest.order();
    private final RepairRound round = RepairRound.of("WO-1", 1, RepairRoundReasonType.FIRST, null, null, "OP-1");
    private RepairAttachmentHandler handler;

    @BeforeEach
    void prepare() {
        handler = new RepairAttachmentHandler(orders, rounds, waits, audit, attachments,
                new RepairWorkflowAccess(roster), assignments);
        when(orders.lockByRepairNo("WO-1")).thenReturn(Optional.of(order));
    }

    @Test
    @DisplayName("接单或预检不会开工，首张有效到岗照按服务器确认时间开工，重传和追加均不重计")
    void startsOnConfirmedArrival() {
        currentRound();
        RepairAssignment item = main();
        item.accept(NOW);
        order.accept(NOW);
        assertThatThrownBy(() -> validate("COMPLETION", WORKER, null)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> validate("ARRIVAL", WORKER, "错误机台", 1)).isInstanceOf(ServiceException.class);
        validateArrival(1, 1);
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.ACCEPTED);
        assertThat(item.getStartedAt()).isNull();
        assertThat(round.getStartedAt()).isNull();
        verifyNoInteractions(audit);

        Attachment first = arrival(1, 1);
        handler.onConfirmed(first, WORKER);
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.REPAIRING);
        assertThat(order.getAcceptedAt()).isEqualTo(NOW);
        assertThat(item.getRespondedAt()).isEqualTo(NOW);
        assertThat(item.getStartedAt()).isEqualTo(first.getUploadedAt());
        assertThat(round.getStartedAt()).isEqualTo(first.getUploadedAt()).isNotEqualTo(first.getShotAt());
        validateArrival(1, 1);
        handler.onConfirmed(first, WORKER);
        handler.onConfirmed(Attachment.confirmed("A2", AttachmentBizType.REPAIR, "WO-1", 1, 1, null,
                AttachmentStage.ARRIVAL, "M01", "another-arrival", "image/jpeg", 123L, NOW.plusMinutes(5),
                null, null, "local-2", "OP-3", WORKER), WORKER);
        assertThat(round.getStartedAt()).isEqualTo(first.getUploadedAt());
        verify(rounds).save(round);
        verify(orders).save(order);
        verify(audit).record(argThat(command -> "ARRIVAL".equals(command.action())
                && "ACCEPTED".equals(command.previousState()) && "REPAIRING".equals(command.nextState())));
        validate("COMPLETION", WORKER, null);
        order.release();
        assertThatThrownBy(() -> validate("COMPLETION", WORKER, null)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("未接单、无现场权限、离线旧轮次、同人旧派工或批次结束均不能开工")
    void rejectsInvalidArrival() {
        currentRound();
        assertThatThrownBy(() -> validateArrival(1, 1)).isInstanceOf(BusinessConflictException.class);
        RepairAssignment item = main();
        item.accept(NOW);
        order.accept(NOW);
        OperatorContext uploadOnly = new OperatorContext(3L, "worker", null, "主修", 1L, 2L,
                Set.of(BizRole.REPAIRER), "APP", Set.of(100401L));
        assertThatThrownBy(() -> validate("ARRIVAL", uploadOnly, "M01", 1)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> validate("ARRIVAL", WORKER, "M01")).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> validateArrival(2, 1)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> validateArrival(1, 2)).isInstanceOf(BusinessConflictException.class);
        item.end(NOW, "HANDOVER");
        assertThatThrownBy(() -> validateArrival(1, 1)).isInstanceOf(BusinessConflictException.class);
        assertThat(round.isArrived()).isFalse();
        assertThat(item.getStartedAt()).isNull();
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("原主修返工凭新一轮首次确认的到岗照开工，保留前轮时间且不制造本人回执")
    void reworkStartsNewRound() {
        round.markArrived(NOW);
        order.confirmRework(2);
        RepairAssignment item = main();
        item.continueWork();
        RepairRound next = RepairRound.of("WO-1", 2, RepairRoundReasonType.REWORK, "返工", 1, "OP-2");
        when(rounds.findForUpdateByRepairNoAndRoundNo("WO-1", 2)).thenReturn(Optional.of(next));
        assertThatThrownBy(() -> validateArrival(1, 1)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> validateArrival(2, null)).isInstanceOf(BusinessConflictException.class);
        validateArrival(2, 1);
        Attachment photo = arrival(2, 1);
        handler.onConfirmed(photo, WORKER);
        assertThat(next.getStartedAt()).isEqualTo(photo.getUploadedAt());
        assertThat(round.getStartedAt()).isEqualTo(NOW);
        assertThat(item.getRespondedAt()).isNull();
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.REPAIRING);
    }

    @Test
    @DisplayName("同轮交接后新主修拍照只开始新批次，不改首张时间或结束原待料")
    void reassignmentKeepsFirstArrivalAndWait() {
        currentRound();
        round.markArrived(NOW);
        RepairAssignment item = main();
        item.accept(NOW.plusMinutes(10));
        order.accept(NOW.plusMinutes(10));
        when(waits.findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc("WO-1"))
                .thenReturn(List.of(RepairWaitRecord.of("WO-1", 1, "PO-1", NOW, 3L, "OP-1")));
        validateArrival(1, 1);
        Attachment photo = arrival(1, 1);
        handler.onConfirmed(photo, WORKER);
        assertThat(round.getStartedAt()).isEqualTo(NOW);
        assertThat(item.getStartedAt()).isEqualTo(photo.getUploadedAt());
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.PURCHASING);
    }

    @Test
    @DisplayName("旧版开工或主任代记仍须到岗照才计本轮工时，上传不会重开批次")
    void legacyAndProxyStartKeepIndependentEvidence() {
        currentRound();
        RepairAssignment item = main();
        item.start(NOW, true);
        order.transition(RepairOrderStatus.REPAIRING, null, NOW);
        assertThatThrownBy(() -> validate("COMPLETION", WORKER, null)).isInstanceOf(ServiceException.class);
        validate("ARRIVAL", WORKER, "M01");
        Attachment photo = arrival(1, null);
        handler.onConfirmed(photo, WORKER);
        assertThat(round.getStartedAt()).isEqualTo(photo.getUploadedAt());
        assertThat(item.getStartedAt()).isEqualTo(NOW);
        assertThat(item.getRespondedAt()).isNull();
        validate("COMPLETION", WORKER, null);
    }

    @Test
    @DisplayName("同轮改派又回到原主修时，无批次旧照既不能开工，也不能在开工后冒充本批次照片")
    void returningMainCannotReuseUnnumberedEvidence() {
        currentRound();
        RepairAssignment old = RepairLifecycleTest.main(order);
        old.start(NOW, true);
        old.end(NOW.plusMinutes(2), "REASSIGN");
        RepairAssignment current = RepairAssignment.dispatch(order, 3, 3L, false, null, 4L,
                NOW.plusMinutes(10), false);
        ReflectionTestUtils.setField(current, "id", 10L);
        order.assign(current, "主修");
        order.accept(NOW.plusMinutes(11));
        current.accept(NOW.plusMinutes(11));
        when(assignments.findForUpdateById(10L)).thenReturn(Optional.of(current));
        when(assignments.lockOtherMainAssignments("WO-1", 1, 3L, 10L)).thenReturn(List.of(old));
        assertThatThrownBy(() -> validateArrival(1, null)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> validateArrival(1, 1)).isInstanceOf(BusinessConflictException.class);
        assertThat(current.getStartedAt()).isNull();
        validateArrival(1, 3);
        order.startRepair(current, false, NOW.plusMinutes(12));
        round.markArrived(NOW.plusMinutes(12));
        assertThatThrownBy(() -> validateArrival(1, null)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> validate("COMPLETION", WORKER, null)).isInstanceOf(BusinessConflictException.class);
        validate("COMPLETION", WORKER, null, 3);
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("英文补拍原因和原照编号完整保留，原图重试仅追加一张，不重复开工")
    void retryArrivalSupplement() {
        currentRound();
        RepairAssignment item = main();
        item.accept(NOW);
        order.accept(NOW);
        Attachment first = arrival(1, 1);
        handler.onConfirmed(first, WORKER);
        when(current.current()).thenReturn(WORKER);
        when(handlers.orderedStream()).thenAnswer(call -> Stream.of(handler));
        when(attachments.findByAttachmentNo("A1")).thenReturn(Optional.of(first));
        when(numbers.nextAttachmentNo()).thenReturn("A2");
        when(numbers.nextOperationNo()).thenReturn("OP-3");
        when(storage.put(any(String.class), any(), eq(1L), eq("image/jpeg")))
                .thenReturn(new StoredObject("photos", "second", 1L, "image/jpeg"));
        when(attachments.saveAndFlush(any())).thenAnswer(call -> {
            Attachment saved = call.getArgument(0);
            when(attachments.findByBizTypeAndClientRecordId(AttachmentBizType.REPAIR, "local-2"))
                    .thenReturn(Optional.of(saved));
            return saved;
        });
        var service = new AttachmentService(attachments, storage, numbers, current, access, audit, handlers);
        var command = new AttachmentUploadCommand("REPAIR", "WO-1", "SUPPLEMENT", 1, 1, null, "M01",
                NOW.plusMinutes(3).toString(), "A1", "abc", "local-2");
        var file = new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1});
        var result = service.upload(command, file);
        assertThat(result.attachmentNo()).isEqualTo("A2");
        assertThat(result.relatedOriginalNo()).isEqualTo(first.getAttachmentNo());
        assertThat(result.supplementReason()).isEqualTo("abc");
        assertThat(service.upload(command, file)).isEqualTo(result);
        assertThat(first.getObjectKey()).isEqualTo("arrival");
        assertThat(round.getStartedAt()).isEqualTo(first.getUploadedAt());
        verify(attachments).saveAndFlush(any());
        verify(storage).put(any(String.class), any(), eq(1L), eq("image/jpeg"));
        verify(rounds).save(round);
    }

    @Test
    @DisplayName("主修补拍沿用原照批次，允许本轮唯一主修的旧版无批次原照，拒绝篡改和跨批次")
    void supplementKeepsOriginalBatch() {
        currentRound();
        RepairAssignment item = main();
        item.accept(NOW);
        order.accept(NOW);
        order.startRepair(item, false, NOW);
        when(attachments.findByAttachmentNo("P1")).thenReturn(Optional.of(original));
        when(original.getBizType()).thenReturn(AttachmentBizType.REPAIR);
        when(original.getBizNo()).thenReturn("WO-1");
        when(original.getRoundNo()).thenReturn(1);
        when(original.getUploaderId()).thenReturn(3L);
        when(original.getStage()).thenReturn(AttachmentStage.ARRIVAL);
        // 旧版原图未保存派次，数据库值为 NULL，区别于无效派次 0。
        when(original.getDispatchNo()).thenReturn(null);
        validate("SUPPLEMENT", WORKER, "M01");
        assertThatThrownBy(() -> validate("SUPPLEMENT", WORKER, "M01", 0)).isInstanceOf(BusinessConflictException.class);
        when(original.getDispatchNo()).thenReturn(1);
        assertThatThrownBy(() -> validate("SUPPLEMENT", WORKER, "M01")).isInstanceOf(BusinessConflictException.class);
        validate("SUPPLEMENT", WORKER, "M01", 1);
        when(original.getDispatchNo()).thenReturn(2);
        assertThatThrownBy(() -> validate("SUPPLEMENT", WORKER, "M01", 1)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> validate("SUPPLEMENT", WORKER, "M01", 2)).isInstanceOf(BusinessConflictException.class);
        assertThat(round.isArrived()).isFalse();
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("验收转交上级后原主任不能继续提交确认照，维修员也没有代传权限")
    void confirmationPhotoRequiresCurrentHandler() {
        currentRound();
        order.transition(RepairOrderStatus.WAIT_CONFIRM, 4L, NOW);
        when(roster.manages(DIRECTOR, 2L)).thenReturn(true);
        validate("CONFIRM", DIRECTOR, null);
        assertThatThrownBy(() -> validate("CONFIRM", WORKER, null)).isInstanceOf(ForbiddenException.class);
        order.escalate(5L);
        assertThatThrownBy(() -> validate("CONFIRM", DIRECTOR, null)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("拒绝其他业务的附件阶段，故障照只允许本车间有授权的主任提交")
    void rejectsUnknownStagesAndIrrelevantEmployee() {
        currentRound();
        assertThat(handler.supports(AttachmentBizType.REPAIR, AttachmentStage.PRODUCT)).isTrue();
        assertThatThrownBy(() -> validate("PRODUCT", WORKER, null)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> validate("FAULT", WORKER, null)).isInstanceOf(ForbiddenException.class);
        validate("FAULT", DIRECTOR, null);
    }

    @Test
    @DisplayName("补拍必须是本人本轮原图，不能用补拍补写首次完工时间")
    void supplementRequiresSameRoundAndUploader() {
        currentRound();
        when(attachments.findByAttachmentNo("P1")).thenReturn(Optional.of(original));
        when(original.getBizType()).thenReturn(AttachmentBizType.REPAIR);
        when(original.getBizNo()).thenReturn("WO-1");
        when(original.getRoundNo()).thenReturn(2, 1);
        when(original.getUploaderId()).thenReturn(3L, 4L);
        when(original.getStage()).thenReturn(AttachmentStage.FAULT);
        when(original.getDispatchNo()).thenReturn(null);
        assertThatThrownBy(() -> validate("SUPPLEMENT", DIRECTOR, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> validate("SUPPLEMENT", DIRECTOR, null)).isInstanceOf(ForbiddenException.class);
        validate("SUPPLEMENT", DIRECTOR, null);
        when(original.getStage()).thenReturn(AttachmentStage.SUPPLEMENT);
        handler.onConfirmed(original, DIRECTOR);
        assertThat(round.isFinished()).isFalse();
        assertThatThrownBy(() -> validate("SUPPLEMENT", DIRECTOR, null)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("终态工单不接受任何额外照片")
    void archivedOrderIsReadOnly() {
        order.confirmSuccess(NOW);
        assertThatThrownBy(() -> validate("SUPPLEMENT", DIRECTOR, null)).isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> validate("FAULT", DIRECTOR, null)).isInstanceOf(BusinessConflictException.class);
    }

    private void currentRound() {
        when(rounds.findForUpdateByRepairNoAndRoundNo("WO-1", 1)).thenReturn(Optional.of(round));
    }

    private RepairAssignment main() {
        RepairAssignment item = RepairLifecycleTest.main(order);
        when(assignments.findForUpdateById(item.getId())).thenReturn(Optional.of(item));
        return item;
    }

    private void validateArrival(int roundNo, Integer dispatchNo) {
        handler.validate(new AttachmentUploadCommand("REPAIR", "WO-1", "ARRIVAL", roundNo, dispatchNo,
                null, "M01", NOW.toString(), null, null, "local-1"), WORKER);
    }

    private Attachment arrival(int roundNo, Integer dispatchNo) {
        when(audit.record(any(AuditCommand.class))).thenReturn(event);
        return Attachment.confirmed("A1", AttachmentBizType.REPAIR, "WO-1", roundNo, dispatchNo, null,
                AttachmentStage.ARRIVAL, "M01", "arrival", "image/jpeg", 123L, NOW.plusMinutes(2),
                null, null, "local-1", "OP-2", WORKER);
    }

    private void validate(String stage, OperatorContext operator, String machineCode) {
        validate(stage, operator, machineCode, null);
    }

    private void validate(String stage, OperatorContext operator, String machineCode, Integer dispatchNo) {
        handler.validate(new AttachmentUploadCommand("REPAIR", "WO-1", stage, 1, dispatchNo, null, machineCode,
                NOW.toString(), "P1", "重新拍摄", "local-1"), operator);
    }
}
