package com.scxd.gig.repair.service;

import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.repair.access.RepairAttachmentHandler;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairRoundReasonType;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.workflow.service.RosterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** 维修附件按原单、轮次、现场角色和当前状态共同校验。 */
@ExtendWith(MockitoExtension.class)
class RepairAttachmentHandlerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 8, 0);
    private static final OperatorContext WORKER = new OperatorContext(3L, "worker", null, "主修", 1L, 2L,
            Set.of(BizRole.REPAIRER), "APP", Set.of(100401L));
    private static final OperatorContext DIRECTOR = new OperatorContext(4L, "director", null, "主任", 1L, 2L,
            Set.of(BizRole.WORKSHOP_DIRECTOR), "WEB", Set.of(100401L, 100201L, 100204L));

    @Mock private RepairOrderRepository orders;
    @Mock private RepairRoundRepository rounds;
    @Mock private RepairWaitRecordRepository waits;
    @Mock private AttachmentRepository attachments;
    @Mock private RosterService roster;
    @Mock private Attachment original;
    private final RepairOrder order = RepairLifecycleTest.order();
    private final RepairRound round = RepairRound.of("WO-1", 1, RepairRoundReasonType.FIRST, null, null, "OP-1");
    private RepairAttachmentHandler handler;

    @BeforeEach
    void prepare() {
        handler = new RepairAttachmentHandler(orders, rounds, waits, null, attachments, new RepairWorkflowAccess(roster));
        when(orders.lockByRepairNo("WO-1")).thenReturn(Optional.of(order));
    }

    @Test
    @DisplayName("已接单尚未开工时不能用到岗照自动开工，开工后需核实水印")
    void photoCannotStartWork() {
        currentRound();
        order.accept(NOW);
        assertThatThrownBy(() -> validate("ARRIVAL", WORKER, "M01")).isInstanceOf(BusinessConflictException.class);
        order.transition(RepairOrderStatus.REPAIRING, null, NOW);
        assertThatThrownBy(() -> validate("ARRIVAL", WORKER, "错误机台")).isInstanceOf(ServiceException.class);
        validate("ARRIVAL", WORKER, "M01");
        assertThatThrownBy(() -> validate("COMPLETION", WORKER, null)).isInstanceOf(ServiceException.class);
        round.markArrived(NOW);
        validate("COMPLETION", WORKER, null);
        order.release();
        assertThatThrownBy(() -> validate("COMPLETION", WORKER, null)).isInstanceOf(ForbiddenException.class);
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
        when(rounds.findByRepairNoAndRoundNo("WO-1", 1)).thenReturn(Optional.of(round));
    }

    private void validate(String stage, OperatorContext operator, String machineCode) {
        handler.validate(new AttachmentUploadCommand("REPAIR", "WO-1", stage, 1, null, null, machineCode,
                NOW.toString(), "P1", "重新拍摄", "local-1"), operator);
    }
}
