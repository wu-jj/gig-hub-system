package com.scxd.gig.attachment.service;

import com.scxd.gig.attachment.access.AttachmentAccessService;
import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.debug.access.DebugEvidenceHandler;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.InspectionResult;
import com.scxd.gig.debug.enums.RoundReasonType;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.storage.ObjectStorage;
import com.scxd.gig.storage.StoredObject;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static com.scxd.gig.attachment.enums.AttachmentBizType.DEBUG;
import static com.scxd.gig.attachment.enums.AttachmentStage.EVIDENCE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** AC-16：本轮领取人可不传佐证，选择上传时只能确认一张。 */
@ExtendWith(MockitoExtension.class)
class DebugEvidenceUploadTest {
    @Mock private AttachmentRepository attachments;
    @Mock private DebugRoundRepository rounds;
    @Mock private ObjectStorage storage;
    @Mock private CurrentOperatorService current;
    @Mock private SequenceService sequence;
    @Mock private AttachmentAccessService access;
    @Mock private AuditService audit;
    @Mock private ObjectProvider<AttachmentBizHandler> handlers;
    @InjectMocks private AttachmentService service;

    private final OperatorContext inspector = new OperatorContext(6L, "inspector", "E6", "检验员",
            1L, 2L, Set.of(BizRole.INSPECTOR), "APP", Set.of(100108L, 100401L, 100402L));
    private final LocalDateTime submitted = LocalDateTime.of(2026, 12, 12, 20, 0);
    private final MockMultipartFile file = new MockMultipartFile("file", "proof.jpg", "image/jpeg", new byte[]{1});

    @BeforeEach
    void prepare() {
        when(current.current()).thenReturn(inspector);
        when(handlers.orderedStream()).thenAnswer(call -> Stream.of(new DebugEvidenceHandler(rounds)));
    }

    @Test
    @DisplayName("返工轮第一张按本轮加锁后确认，历史轮不占用新轮名额，不触发检验判定")
    void firstPhotoOfRework() {
        DebugRound round = claimed();
        allowStorage();
        var result = service.upload(command("first", 2), file);
        var calls = inOrder(access, rounds, attachments, sequence, storage, audit);
        calls.verify(access).requireScope(inspector, DEBUG, "D1");
        calls.verify(rounds).lockCurrentInspection("D1", 2, 3);
        calls.verify(attachments).findFirstByBizTypeAndBizNoAndStageAndRoundNo(DEBUG, "D1", EVIDENCE, 2);
        calls.verify(sequence).nextAttachmentNo();
        calls.verify(storage).put(anyString(), any(), eq(1L), eq("image/jpeg"));
        calls.verify(attachments).saveAndFlush(any(Attachment.class));
        calls.verify(audit).record(any());
        assertThat(result.attachmentNo()).isEqualTo("AT1");
        assertThat(result.roundNo()).isEqualTo(2);
        assertThat(result.stage()).isEqualTo("EVIDENCE");
        assertThat(round.isJudged()).isFalse();
    }

    @Test
    @DisplayName("另一上传在等待轮次锁期间已提交，不同编号或没有编号的第二张均不落文件")
    void rejectSecondPhotoAfterLock() throws NoSuchMethodException {
        claimed();
        when(attachments.findFirstByBizTypeAndBizNoAndStageAndRoundNo(DEBUG, "D1", EVIDENCE, 2))
                .thenReturn(Optional.of(confirmed()));
        assertThatThrownBy(() -> service.upload(command("second", 2), file))
                .isInstanceOf(BusinessConflictException.class).hasMessageContaining("最多一张");
        assertThatThrownBy(() -> service.upload(command(null, 2), file))
                .isInstanceOf(BusinessConflictException.class);
        var calls = inOrder(attachments, rounds);
        calls.verify(attachments).findByBizTypeAndClientRecordId(DEBUG, "second");
        calls.verify(rounds).lockCurrentInspection("D1", 2, 3);
        calls.verify(attachments).findFirstByBizTypeAndBizNoAndStageAndRoundNo(DEBUG, "D1", EVIDENCE, 2);
        verifyNoInteractions(sequence, storage, audit);
        verify(attachments, never()).saveAndFlush(any());
        // 轮次串行与当前读缺一不可；此处检查仓储锁声明，不替代数据库并发验收。
        assertThat(DebugRoundRepository.class.getMethod("lockCurrentInspection",
                String.class, Integer.class, Integer.class).getAnnotation(Lock.class).value())
                .isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(AttachmentRepository.class.getMethod("findFirstByBizTypeAndBizNoAndStageAndRoundNo",
                AttachmentBizType.class, String.class, AttachmentStage.class, Integer.class)
                .getAnnotation(Lock.class).value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    @DisplayName("同编号并发重传在锁后取回原结果，仍需本人及原单读取权限")
    void replayAfterLock() {
        claimed();
        when(attachments.findFirstByBizTypeAndBizNoAndStageAndRoundNo(DEBUG, "D1", EVIDENCE, 2))
                .thenReturn(Optional.of(confirmed()));
        var result = service.upload(command("first", 2), file);
        assertThat(result.attachmentNo()).isEqualTo("AT1");
        assertThat(result.operationNo()).isEqualTo("OP1");
        verify(access).requireReadable(inspector, DEBUG, "D1");
        verifyNoInteractions(sequence, storage, audit);
        verify(attachments, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("已判定后同一客户端凭证仍能重传，旧轮、新编号及非领取人不得追加")
    void rejectStaleRoundAndOtherClaimant() {
        when(attachments.findByBizTypeAndClientRecordId(DEBUG, "first")).thenReturn(Optional.of(confirmed()));
        assertThat(service.upload(command("first", 2), file).attachmentNo()).isEqualTo("AT1");
        verifyNoInteractions(rounds);
        assertThatThrownBy(() -> service.upload(command("new", null), file)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.upload(command("new", 1), file)).isInstanceOf(BusinessConflictException.class);
        DebugRound round = submittedRound();
        when(rounds.lockCurrentInspection("D1", 2, 3)).thenReturn(Optional.of(round));
        assertThatThrownBy(() -> service.upload(command("new", 2), file)).isInstanceOf(ForbiddenException.class);
        round.claim(7L, "其他检验员", submitted.plusMinutes(1));
        assertThatThrownBy(() -> service.upload(command("new", 2), file)).isInstanceOf(ForbiddenException.class);
        round.inspect(InspectionResult.QUALIFIED, 7L, "其他检验员", submitted.plusMinutes(2), null);
        assertThatThrownBy(() -> service.upload(command("new", 2), file)).isInstanceOf(BusinessConflictException.class);
        verifyNoInteractions(sequence, storage, audit);
    }

    @Test
    @DisplayName("调试产品照与采购佐证不走检验轮次的限张校验")
    void unrelatedStagesRemainIndependent() {
        allowStorage();
        service.upload(new AttachmentUploadCommand("DEBUG", "D1", "PRODUCT", 2, 3, null, null,
                submitted.toString(), null, null, "product"), file);
        assertThat(new DebugEvidenceHandler(rounds).supports(AttachmentBizType.PURCHASE,
                AttachmentStage.PURCHASE_EVIDENCE)).isFalse();
        verifyNoInteractions(rounds);
        verify(attachments, never()).findFirstByBizTypeAndBizNoAndStageAndRoundNo(any(), any(), any(), any());
        verify(attachments).saveAndFlush(any(Attachment.class));
    }

    private void allowStorage() {
        when(sequence.nextAttachmentNo()).thenReturn("AT1");
        when(sequence.nextOperationNo()).thenReturn("OP1");
        when(storage.put(anyString(), any(), eq(1L), eq("image/jpeg")))
                .thenReturn(new StoredObject("photos", "proof", 1L, "image/jpeg"));
        when(attachments.saveAndFlush(any(Attachment.class))).thenAnswer(call -> call.getArgument(0));
    }

    private DebugRound submittedRound() {
        DebugRound round = DebugRound.of("D1", 2, 3, RoundReasonType.REWORK, null, null, 1, "OP0");
        round.submit(3, 4L, "调试员", submitted, null);
        return round;
    }

    private DebugRound claimed() {
        DebugRound round = submittedRound();
        round.claim(inspector.userId(), "检验员", submitted.plusMinutes(1));
        when(rounds.lockCurrentInspection("D1", 2, 3)).thenReturn(Optional.of(round));
        return round;
    }

    private Attachment confirmed() {
        return Attachment.confirmed("AT1", DEBUG, "D1", 2, 3, null, EVIDENCE, null, "proof", "image/jpeg",
                1L, submitted.plusMinutes(2), null, null, "first", "OP1", inspector);
    }

    private AttachmentUploadCommand command(String clientRecord, Integer round) {
        return new AttachmentUploadCommand("DEBUG", "D1", "EVIDENCE", round, 3, null, null,
                submitted.plusMinutes(2).toString(), null, null, clientRecord);
    }
}
