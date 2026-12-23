package com.scxd.gig.attachment.service;

import com.scxd.gig.attachment.access.AttachmentAccessService;
import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 客户端重传只能取回本人同一轮的同一份凭证，不能借用已知的照片编号读取其他业务。 */
class AttachmentRetryTest {

    private final AttachmentRepository attachments = mock(AttachmentRepository.class);
    private final AttachmentAccessService access = mock(AttachmentAccessService.class);
    private final CurrentOperatorService users = mock(CurrentOperatorService.class);
    private final AttachmentBizHandler handler = mock(AttachmentBizHandler.class);
    private final ObjectProvider<AttachmentBizHandler> handlers = new ObjectProvider<>() {
        @Override
        public Stream<AttachmentBizHandler> orderedStream() {
            return Stream.of(handler);
        }
    };
    private final AttachmentService service = new AttachmentService(attachments, null, null, users, access, null, handlers);
    private final MockMultipartFile photo = new MockMultipartFile("file", "repair.jpg", "image/jpeg", new byte[]{1});

    private final Attachment saved = Attachment.confirmed("AT-000001", AttachmentBizType.REPAIR, "WO-1", 2,
            null, null, AttachmentStage.COMPLETION, null, "proof", "image/jpeg", 1L,
            null, null, null, "record-1", "OP-000001", worker(1L));

    @BeforeEach
    void prepare() {
        when(attachments.findByBizTypeAndClientRecordId(AttachmentBizType.REPAIR, "record-1"))
                .thenReturn(Optional.of(saved));
        when(users.current()).thenReturn(worker(1L));
    }

    @Test
    void 本人同轮重复提交仍需校验读取权限() {
        assertEquals("AT-000001", service.upload(command("WO-1", 2, "COMPLETION"), photo).attachmentNo());
        verify(access).requireReadable(worker(1L), AttachmentBizType.REPAIR, "WO-1");
    }

    @Test
    void 等待工单锁时已由并发请求确认则直接回放不重复写附件() {
        var command = command("WO-1", 2, "COMPLETION");
        when(attachments.findByBizTypeAndClientRecordId(AttachmentBizType.REPAIR, "record-1"))
                .thenReturn(Optional.empty()).thenReturn(Optional.of(saved));
        when(handler.supports(AttachmentBizType.REPAIR, AttachmentStage.COMPLETION)).thenReturn(true);
        assertEquals("AT-000001", service.upload(command, photo).attachmentNo());
        verify(handler).validate(command, worker(1L));
        verify(access).requireReadable(worker(1L), AttachmentBizType.REPAIR, "WO-1");
        verify(attachments, never()).saveAndFlush(any(Attachment.class));
    }

    @Test
    void 切换账号或更换工单轮次阶段均拒绝复用编号() {
        assertThrows(BusinessConflictException.class, () -> service.upload(command("WO-2", 2, "COMPLETION"), photo));
        assertThrows(BusinessConflictException.class, () -> service.upload(command("WO-1", 1, "COMPLETION"), photo));
        assertThrows(BusinessConflictException.class, () -> service.upload(command("WO-1", 2, "FAULT"), photo));
        when(users.current()).thenReturn(worker(2L));
        assertThrows(BusinessConflictException.class, () -> service.upload(command("WO-1", 2, "COMPLETION"), photo));
    }

    private OperatorContext worker(Long id) {
        return new OperatorContext(id, "worker", "E" + id, "维修员", 1L, 1L,
                Set.of(BizRole.REPAIRER), "APP", Set.of(100401L, 100402L));
    }

    private AttachmentUploadCommand command(String order, int round, String stage) {
        return new AttachmentUploadCommand("REPAIR", order, stage, round, null, null, null,
                "2026-12-12T08:00:00", null, null, "record-1");
    }
}
