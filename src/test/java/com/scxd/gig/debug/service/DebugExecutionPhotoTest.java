package com.scxd.gig.debug.service;

import com.scxd.gig.attachment.access.AttachmentAccessService;
import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.enums.AttachmentSyncStatus;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.attachment.service.AttachmentService;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.debug.access.DebugExecutionPhotoHandler;
import com.scxd.gig.debug.command.DebugSubmitCommand;
import com.scxd.gig.debug.dto.DebugActionResult;
import com.scxd.gig.debug.dto.DebugFeedbackDTO;
import com.scxd.gig.debug.entity.DebugFeedback;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.debug.enums.RoundReasonType;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.storage.ObjectStorage;
import com.scxd.gig.storage.StoredObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static com.scxd.gig.attachment.enums.AttachmentBizType.DEBUG;
import static com.scxd.gig.attachment.enums.AttachmentStage.PRODUCT;
import static com.scxd.gig.attachment.enums.AttachmentStage.STATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 同轮重派使用主单当前派次，跨轮返工必须新增产品照，上传本身不触发送检。 */
@ExtendWith(MockitoExtension.class)
class DebugExecutionPhotoTest {
    private static final String NO = "WO-20261222-005";
    private static final LocalDateTime SHOT = LocalDateTime.of(2026, 12, 22, 10, 30);
    private final MockMultipartFile image = new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1});
    private final OperatorContext worker = debugger(4L);
    private final DebugOrder order = DebugOrder.pendingPrep(NO, 1L, 2L, 3L, 4L, "A05", "机台",
            5L, "型号", 6L, "精车", null, null, null, 8L);
    @Mock private CurrentOperatorService current;
    @Mock private DebugOrderRepository orders;
    @Mock private DebugRoundRepository rounds;
    @Mock private AttachmentRepository attachments;
    @Mock private AttachmentAccessService access;
    @Mock private ObjectProvider<AttachmentBizHandler> handlers;
    @Mock private SequenceService numbers;
    @Mock private ObjectStorage storage;
    @Mock private AuditService audit;
    @Mock private NotificationService notifications;
    @Mock private IdempotencyService requests;
    @Mock private UserRepository users;
    @InjectMocks private AttachmentService upload;
    @InjectMocks private DebugOrderService debug;

    @BeforeEach
    void reissued() {
        order.dispatch(2, worker.userId(), "调试员", SHOT.minusMinutes(10));
        order.accept(DebugOrderStatus.DEBUGGING);
        when(current.current()).thenReturn(worker);
        when(orders.findByOrderNoAndWorkshopId(NO, 2L)).thenReturn(Optional.of(order));
    }

    @Test
    @DisplayName("同轮换派后新批次双照可补传，产品照无需机台号，送检后原编号重传仍返回首次确认")
    void uploadSubmitAndReplay() {
        allowUpload();
        DebugRound round = lockRound(RoundReasonType.FIRST);
        when(numbers.nextAttachmentNo()).thenReturn("AT1", "AT2");
        when(numbers.nextOperationNo()).thenReturn("OP1", "OP2");
        when(storage.put(anyString(), any(), eq(1L), eq("image/jpeg")))
                .thenReturn(new StoredObject("photos", "key", 1L, "image/jpeg"));
        when(attachments.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        var station = command(STATION, 1, 2, "A05");
        var product = command(PRODUCT, 1, 2, null);
        assertThat(upload.upload(station, image).uploaderId()).isEqualTo(worker.userId());
        assertThat(upload.upload(product, image).attachmentNo()).isEqualTo("AT2");
        assertThat(round.isSubmitted()).isFalse();
        assertThat(round.getDispatchNo()).isEqualTo(1);
        var photos = ArgumentCaptor.forClass(Attachment.class);
        verify(attachments, times(2)).saveAndFlush(photos.capture());
        prepareSubmit();
        when(attachments.findForSubmissionByBizTypeAndBizNoAndRoundNo(DEBUG, NO, 1))
                .thenReturn(photos.getAllValues());
        assertThat(submit().status()).isEqualTo("WAIT_INSPECT");
        assertThat(round.getDispatchNo()).isEqualTo(2);
        assertThat(round.getSubmittedBy()).isEqualTo(worker.userId());
        when(attachments.findByBizTypeAndClientRecordId(DEBUG, "PRODUCT")).thenReturn(Optional.of(photos.getValue()));
        assertThat(upload.upload(product, image).attachmentNo()).isEqualTo("AT2");
        verify(access).requireReadable(worker, DEBUG, NO);
        verify(storage, times(2)).put(anyString(), any(), anyLong(), anyString());
        verify(attachments, times(2)).saveAndFlush(any());
    }

    @Test
    @DisplayName("旧派次、旧轮次、缺少派次、机台不符、他人及非执行状态全部在写文件前拒绝")
    void rejectInvalidPhotosBeforeStorage() {
        allowUpload();
        var product = command(PRODUCT, 1, 2, null);
        assertThatThrownBy(() -> upload.upload(command(STATION, 1, 2, "A01"), image))
                .isInstanceOf(ServiceException.class).hasMessageContaining("机台");
        assertThatThrownBy(() -> upload.upload(command(PRODUCT, 1, null, null), image))
                .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> upload.upload(command(PRODUCT, 1, 1, null), image))
                .isInstanceOf(BusinessConflictException.class);
        order.startRework(2);
        assertThatThrownBy(() -> upload.upload(product, image)).isInstanceOf(BusinessConflictException.class);
        when(current.current()).thenReturn(debugger(9L), worker);
        var rework = command(PRODUCT, 2, 2, null);
        assertThatThrownBy(() -> upload.upload(rework, image)).isInstanceOf(ForbiddenException.class);
        order.backToPendingPrep();
        assertThatThrownBy(() -> upload.upload(rework, image)).isInstanceOf(BusinessConflictException.class);
        verifyNoInteractions(rounds, numbers, storage, audit);
        verify(attachments, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("轮次已经提交即拒绝新上传，即使主单显示仍在调试中")
    void rejectSubmittedRound() {
        allowUpload();
        lockRound(RoundReasonType.FIRST).submit(2, 4L, "调试员", SHOT, null);
        assertThatThrownBy(() -> upload.upload(command(PRODUCT, 1, 2, null), image))
                .isInstanceOf(BusinessConflictException.class);
        verifyNoInteractions(numbers, storage, audit);
    }

    @Test
    @DisplayName("旧派次、他人、未确认和错误机台的历史凭证不能替代当前双照")
    void rejectInvalidHistory() {
        lockRound(RoundReasonType.FIRST);
        useSubmitRequest();
        Attachment pending = photo(PRODUCT, 2, worker, null);
        ReflectionTestUtils.setField(pending, "syncStatus", AttachmentSyncStatus.PENDING);
        when(attachments.findForSubmissionByBizTypeAndBizNoAndRoundNo(DEBUG, NO, 1))
                .thenReturn(List.of(photo(STATION, 2, worker, "A05"), pending, photo(PRODUCT, 1, worker, null),
                        photo(PRODUCT, 2, debugger(9L), null)))
                .thenReturn(List.of(photo(PRODUCT, 2, worker, null), photo(STATION, 2, worker, "A01"),
                        photo(STATION, 1, worker, "A05"), photo(STATION, 2, debugger(9L), "A05")));
        assertThatThrownBy(this::submit).isInstanceOf(ServiceException.class).hasMessageContaining("产品完工照");
        assertThatThrownBy(this::submit).isInstanceOf(ServiceException.class).hasMessageContaining("工位照");
        verifyNoInteractions(audit, notifications);
        verify(rounds, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = RoundReasonType.class, names = {"REWORK", "CORRECTION"})
    @DisplayName("返工和纠错执行轮只要求本轮新产品照，不额外要求工位照")
    void newProductPhotoForEachExecutionRound(RoundReasonType reason) {
        if (reason == RoundReasonType.REWORK) {
            order.startRework(2);
        } else {
            order.startCorrection(2, DebugOrderStatus.REWORKING);
        }
        lockRound(reason);
        prepareSubmit();
        when(attachments.findForSubmissionByBizTypeAndBizNoAndRoundNo(DEBUG, NO, 2))
                .thenReturn(List.of()).thenReturn(List.of(photo(PRODUCT, 2, worker, null)));
        assertThatThrownBy(this::submit).isInstanceOf(ServiceException.class).hasMessageContaining("产品完工照");
        assertThat(submit().status()).isEqualTo("WAIT_INSPECT");
    }

    @ParameterizedTest
    @EnumSource(value = AttachmentStage.class, names = {"STATION", "PRODUCT"})
    @DisplayName("送检后本人可追加本批本轮执行照，旧版工位补拍沿用原图机台校验")
    void supplementAfterSubmit(AttachmentStage stage) {
        allowUpload();
        order.submitForInspect();
        lockRound(RoundReasonType.FIRST).submit(2, 4L, "调试员", SHOT, null);
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(photo(stage, 2, worker, "A05")));
        when(numbers.nextAttachmentNo()).thenReturn("AT3");
        when(numbers.nextOperationNo()).thenReturn("OP3");
        when(storage.put(anyString(), any(), eq(1L), eq("image/jpeg")))
                .thenReturn(new StoredObject("photos", "key", 1L, "image/jpeg"));
        when(attachments.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        assertThat(upload.upload(supplement(), image).attachmentNo()).isEqualTo("AT3");
        assertThat(order.getStatus()).isEqualTo(DebugOrderStatus.WAIT_INSPECT);
        verify(orders, never()).save(any());
    }

    @Test
    @DisplayName("同车间检验员和其他调试员不能补拍执行照，原调试员也不能借补拍追加检验佐证")
    void rejectSupplementByRoleOrStage() {
        allowUpload();
        order.submitForInspect();
        var inspector = new OperatorContext(8L, "inspector", "E8", "检验员", 1L, 2L,
                Set.of(BizRole.INSPECTOR), "APP", Set.of(100401L));
        when(current.current()).thenReturn(inspector, debugger(9L), worker);
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(photo(PRODUCT, 2, worker, null)));
        assertThatThrownBy(() -> upload.upload(supplement(), image)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> upload.upload(supplement(), image)).isInstanceOf(ForbiddenException.class);
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(photo(AttachmentStage.EVIDENCE, 2, inspector, null)));
        assertThatThrownBy(() -> upload.upload(supplement(), image)).isInstanceOf(ServiceException.class);
        verifyNoInteractions(numbers, storage, audit);
    }

    @Test
    @DisplayName("填当前派次轮次不能补拍旧派次、旧轮次、他人或机台不符的原图")
    void rejectMismatchedOriginal() {
        allowUpload();
        var oldRound = photo(PRODUCT, 2, worker, null);
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(photo(PRODUCT, 1, worker, null)));
        assertThatThrownBy(() -> upload.upload(supplement(), image)).isInstanceOf(BusinessConflictException.class);
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(photo(STATION, 2, worker, "A01")));
        assertThatThrownBy(() -> upload.upload(supplement(), image)).isInstanceOf(ServiceException.class);
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(photo(PRODUCT, 2, debugger(9L), null)));
        assertThatThrownBy(() -> upload.upload(supplement(), image)).isInstanceOf(ForbiddenException.class);
        order.startRework(2);
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(oldRound));
        assertThatThrownBy(() -> upload.upload(supplement(), image)).isInstanceOf(BusinessConflictException.class);
        verifyNoInteractions(numbers, storage, audit);
    }

    @Test
    @DisplayName("弹窗反馈照必须由本次被派人提交，不能绑定其他批次或被当作执行照")
    void currentFeedbackPhotos() {
        var handler = new DebugExecutionPhotoHandler(orders, rounds, attachments);
        var authorized = new OperatorContext(4L, "worker", "E4", "调试员", 1L, 2L,
                Set.of(BizRole.DEBUGGER), "APP", Set.of(100401L, 100105L));
        assertThat(handler.supports(DEBUG, AttachmentStage.FEEDBACK)).isTrue();
        var feedback = command(AttachmentStage.FEEDBACK, 1, 2, null);
        assertThatThrownBy(() -> handler.validate(feedback, current.current())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> handler.validate(command(AttachmentStage.FEEDBACK, 1, 1, null), authorized))
                .isInstanceOf(BusinessConflictException.class);
        lockRound(RoundReasonType.FIRST);
        handler.validate(feedback, authorized);
        order.backToPendingPrep();
        assertThatThrownBy(() -> handler.validate(feedback, authorized)).isInstanceOfAny(
                BusinessConflictException.class, ForbiddenException.class);
    }

    @Test
    @DisplayName("现场反馈只显示本单本派本轮本人反馈照片和相应补拍，不混入工位照、产品照及其他批次")
    void feedbackKeepsOriginalPhotos() {
        var handler = new DebugExecutionPhotoHandler(orders, rounds, attachments);
        var authorized = new OperatorContext(4L, "worker", "E4", "调试员", 1L, 2L,
                Set.of(BizRole.DEBUGGER), "APP", Set.of(100401L, 100105L));
        when(current.current()).thenReturn(authorized);
        lockRound(RoundReasonType.FIRST);
        handler.validate(command(AttachmentStage.FEEDBACK, 1, 2, null), current.current());
        var feedback = DebugFeedback.of("FB", NO, 2, 1, "刀具", "缺刀具", 4L, "调试员", SHOT, "OP");
        var proof = AttachmentDTO.of(photo(AttachmentStage.FEEDBACK, 2, worker, null));
        var extra = AttachmentDTO.of(Attachment.confirmed("AT2", DEBUG, NO, 1, 2, null, AttachmentStage.SUPPLEMENT,
                null, "key", "image/jpeg", 1L, SHOT, "AT", "补充现场信息", "extra", "OP", worker));
        var unrelated = List.of(AttachmentDTO.of(photo(STATION, 2, worker, "A05")),
                AttachmentDTO.of(photo(PRODUCT, 2, worker, null)),
                AttachmentDTO.of(photo(AttachmentStage.FEEDBACK, 1, worker, null)),
                AttachmentDTO.of(photo(AttachmentStage.FEEDBACK, 2, debugger(9L), null)));
        assertThat(DebugFeedbackDTO.of(feedback, unrelated).attachmentNos()).isEmpty();
        assertThat(DebugFeedbackDTO.of(feedback, List.of(extra, proof)).attachmentNos()).containsExactly("AT", "AT2");
    }

    @Test
    @DisplayName("待接单时仅有反馈权限的本人可补拍反馈照，不能提前补拍产品照")
    void feedbackBeforeAcceptance() {
        order.dispatch(2, worker.userId(), "调试员", SHOT);
        var handler = new DebugExecutionPhotoHandler(orders, rounds, attachments);
        var authorized = new OperatorContext(4L, "worker", "E4", "调试员", 1L, 2L,
                Set.of(BizRole.DEBUGGER), "APP", Set.of(100401L, 100105L));
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(photo(AttachmentStage.FEEDBACK, 2, worker, null)));
        assertThatThrownBy(() -> handler.validate(supplement(), current.current())).isInstanceOf(ForbiddenException.class);
        lockRound(RoundReasonType.FIRST);
        handler.validate(supplement(), authorized);
        when(attachments.findByAttachmentNo("AT")).thenReturn(Optional.of(photo(PRODUCT, 2, worker, null)));
        assertThatThrownBy(() -> handler.validate(supplement(), authorized)).isInstanceOf(BusinessConflictException.class);
    }

    private AttachmentUploadCommand supplement() {
        return new AttachmentUploadCommand("DEBUG", NO, "SUPPLEMENT", order.getCurrentRoundNo(), 2,
                null, null, SHOT.toString(), "AT", "原照模糊", null);
    }

    private void allowUpload() {
        when(handlers.orderedStream()).thenAnswer(call -> Stream.of(new DebugExecutionPhotoHandler(orders, rounds, attachments)));
    }

    private DebugRound lockRound(RoundReasonType reason) {
        DebugRound round = DebugRound.of(NO, order.getCurrentRoundNo(), 1, reason, null, null, null, "OP0");
        when(rounds.findForUpdateByOrderNoAndRoundNo(NO, round.getRoundNo())).thenReturn(Optional.of(round));
        return round;
    }

    private void useSubmitRequest() {
        when(requests.execute(eq("submit"), eq("DEBUG_SUBMIT"), eq(DebugActionResult.class), any()))
                .thenAnswer(call -> call.<Supplier<DebugActionResult>>getArgument(3).get());
    }

    private void prepareSubmit() {
        useSubmitRequest();
        when(orders.save(order)).thenReturn(order);
        when(audit.record(any())).thenAnswer(call -> BizEvent.of("OP3", call.getArgument(0), worker));
    }

    private DebugActionResult submit() {
        return debug.submit(new DebugSubmitCommand("submit", NO, 2, order.getCurrentRoundNo(), 0, null));
    }

    private OperatorContext debugger(Long id) {
        return new OperatorContext(id, "worker", "E4", "调试员", 1L, 2L,
                Set.of(BizRole.DEBUGGER), "APP", Set.of(100401L, 100402L, 100106L));
    }

    private AttachmentUploadCommand command(AttachmentStage stage, Integer round, Integer dispatch, String code) {
        return new AttachmentUploadCommand("DEBUG", NO, stage.name(), round, dispatch, null, code,
                SHOT.toString(), null, null, stage.name());
    }

    private Attachment photo(AttachmentStage stage, int dispatch, OperatorContext operator, String code) {
        return Attachment.confirmed("AT", DEBUG, NO, order.getCurrentRoundNo(), dispatch, null, stage, code,
                "key", "image/jpeg", 1L, SHOT, null, null, null, "OP", operator);
    }
}
