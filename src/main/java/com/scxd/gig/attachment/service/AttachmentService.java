package com.scxd.gig.attachment.service;

import com.scxd.gig.attachment.access.AttachmentAccessService;
import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.dto.AttachmentContent;
import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.storage.ObjectStorage;
import com.scxd.gig.storage.StoredObject;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * 附件服务。
 *
 * <p>上传成功且服务器确认后才算有效凭证；文件存储结果与业务确认分开记录，
 * 存储失败或校验不通过时不会产生附件记录。已确认附件只允许追加补拍，
 * 不提供覆盖或删除入口，原图与补拍关联关系一并保留。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentService {

    private final AttachmentRepository attachmentRepository;

    private final ObjectStorage objectStorage;

    private final SequenceService sequenceService;

    private final CurrentOperatorService currentOperatorService;

    private final AttachmentAccessService attachmentAccessService;

    private final AuditService auditService;

    /**
     * 业务联动处理器：把照片确认与业务事实绑定，未接入的业务类型与阶段不做额外联动。
     */
    private final ObjectProvider<AttachmentBizHandler> bizHandlerProvider;

    // ------------------------------------------------------------------
    // 上传
    // ------------------------------------------------------------------

    /** 使用读已提交，等待主单或轮次锁后能读到另一请求刚确认的同一张照片。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttachmentDTO upload(AttachmentUploadCommand command, MultipartFile file) {
        OperatorContext operator = currentOperatorService.current();
        AttachmentBizType bizType = AttachmentBizType.of(command.bizType());
        AttachmentStage stage = AttachmentStage.of(command.stage());
        String bizNo = requireText(command.bizNo(), "业务单号不能为空");
        String machineCode = normalize(command.machineCode());
        LocalDateTime shotAt = parseShotAt(command.shotAt());
        String relatedOriginalNo = normalize(command.relatedOriginalNo());
        String supplementReason = normalize(command.supplementReason());
        String clientRecordId = normalize(command.clientRecordId());

        requireFile(file);
        requireMachineCode(stage, machineCode);
        attachmentAccessService.requireScope(operator, bizType, bizNo);

        if (null != clientRecordId) {
            Optional<Attachment> existing = attachmentRepository.findByBizTypeAndClientRecordId(bizType, clientRecordId);
            if (existing.isPresent()) {
                return replay(existing.get(), command, operator, bizType, bizNo, stage, relatedOriginalNo);
            }
        }
        if (stage.isSupplement()) {
            requireSupplement(bizType, bizNo, relatedOriginalNo, supplementReason);
        }
        List<AttachmentBizHandler> handlers = resolveHandlers(bizType, stage);
        handlers.forEach(handler -> handler.validate(command, operator));
        // 手动补传与后台重试可能同时通过首次查询。业务校验已锁定工单，写入存储前再核对原记录号。
        if (clientRecordId != null && !handlers.isEmpty()) {
            Optional<Attachment> confirmed = attachmentRepository.findByBizTypeAndClientRecordId(bizType, clientRecordId);
            if (confirmed.isPresent()) {
                return replay(confirmed.get(), command, operator, bizType, bizNo, stage, relatedOriginalNo);
            }
        }
        if (handlers.stream().anyMatch(AttachmentBizHandler::singlePerRound)) {
            // 同轮首张上传也须串行。另一请求可能在等待轮次锁期间成功，分配单号和写文件前再查一次。
            Optional<Attachment> confirmed = attachmentRepository.findFirstByBizTypeAndBizNoAndStageAndRoundNo(
                    bizType, bizNo, stage, command.roundNo());
            if (confirmed.isPresent()) {
                Attachment original = confirmed.get();
                if (clientRecordId != null && clientRecordId.equals(original.getClientRecordId())) {
                    return replay(original, command, operator, bizType, bizNo, stage, relatedOriginalNo);
                }
                throw new BusinessConflictException("本轮检验佐证照最多一张，请刷新后查看已确认的照片");
            }
        }

        String attachmentNo = sequenceService.nextAttachmentNo();
        String objectKey = buildObjectKey(bizType, attachmentNo, file.getOriginalFilename());
        StoredObject stored = putObject(objectKey, file);

        Attachment attachment = Attachment.confirmed(attachmentNo, bizType, bizNo,
                command.roundNo(), command.dispatchNo(), command.purchaseVersion(),
                stage, machineCode, stored.objectKey(), stored.contentType(), stored.size(),
                shotAt, relatedOriginalNo, supplementReason, clientRecordId,
                sequenceService.nextOperationNo(), operator);
        Attachment saved = save(attachment, clientRecordId);
        recordAudit(saved, stage.isSupplement() ? "SUPPLEMENT" : "UPLOAD");
        handlers.forEach(handler -> handler.onConfirmed(saved, operator));
        return AttachmentDTO.of(saved);
    }

    // ------------------------------------------------------------------
    // 读取
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<AttachmentDTO> list(String bizType, String bizNo, String stage, Integer roundNo) {
        OperatorContext operator = currentOperatorService.current();
        AttachmentBizType type = AttachmentBizType.of(bizType);
        String normalizedBizNo = requireText(bizNo, "业务单号不能为空");
        attachmentAccessService.requireReadable(operator, type, normalizedBizNo);
        List<Attachment> attachments;
        if (null != roundNo) {
            attachments = attachmentRepository.findByBizTypeAndBizNoAndRoundNoOrderByUploadedAtAscIdAsc(
                    type, normalizedBizNo, roundNo);
        } else if (StringUtils.hasText(stage)) {
            attachments = attachmentRepository.findByBizTypeAndBizNoAndStageOrderByUploadedAtAscIdAsc(
                    type, normalizedBizNo, AttachmentStage.of(stage));
        } else {
            attachments = attachmentRepository.findByBizTypeAndBizNoOrderByUploadedAtAscIdAsc(type, normalizedBizNo);
        }
        return attachments.stream().map(AttachmentDTO::of).toList();
    }

    /**
     * 生成限时下载链接。水印图未生成时返回原图链接。
     */
    @Transactional(readOnly = true)
    public String downloadUrl(String attachmentNo) {
        Attachment attachment = requireReadable(attachmentNo);
        return objectStorage.presignedDownloadUrl(resolveObjectKey(attachment), null);
    }

    /**
     * 预览与原图共用读取权限及水印选择规则。只在核对业务归属时使用数据库事务，
     * 后续排队、读取照片和压缩图片不占用事务连接。
     */
    @Transactional(readOnly = true)
    String readableObjectKey(String attachmentNo) {
        return resolveObjectKey(requireReadable(attachmentNo));
    }

    /**
     * 读取附件内容，用于鉴权后的直连下载。
     */
    @Transactional(readOnly = true)
    public AttachmentContent content(String attachmentNo) {
        Attachment attachment = requireReadable(attachmentNo);
        String objectKey = resolveObjectKey(attachment);
        InputStream stream = objectStorage.read(objectKey);
        String fileName = objectKey.substring(objectKey.lastIndexOf('/') + 1);
        long size = null == attachment.getFileSize() ? -1L : attachment.getFileSize();
        return new AttachmentContent(stream, attachment.getContentType(), fileName, size);
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    /** 离线重传和并发重传共用校验，均只能取回本人同一单据、轮次、阶段的原凭证。 */
    private AttachmentDTO replay(Attachment original, AttachmentUploadCommand command, OperatorContext operator,
                                 AttachmentBizType bizType, String bizNo, AttachmentStage stage, String relatedOriginalNo) {
        if (!operator.userId().equals(original.getUploaderId()) || !bizNo.equals(original.getBizNo())
                || stage != original.getStage() || !Objects.equals(command.roundNo(), original.getRoundNo())
                || !Objects.equals(command.dispatchNo(), original.getDispatchNo())
                || !Objects.equals(command.purchaseVersion(), original.getPurchaseVersion())
                || !Objects.equals(relatedOriginalNo, original.getRelatedOriginalNo())
                || (stage.isSupplement() && !Objects.equals(normalize(command.supplementReason()), original.getSupplementReason()))) {
            throw new BusinessConflictException("客户端照片编号已用于其他上传，请刷新后核对");
        }
        attachmentAccessService.requireReadable(operator, bizType, bizNo);
        return AttachmentDTO.of(original);
    }

    private Attachment requireReadable(String attachmentNo) {
        OperatorContext operator = currentOperatorService.current();
        Attachment attachment = attachmentRepository.findByAttachmentNo(requireText(attachmentNo, "附件编号不能为空"))
                .orElseThrow(() -> new ServiceException("附件不存在"));
        attachmentAccessService.requireReadable(operator, attachment.getBizType(), attachment.getBizNo());
        return attachment;
    }

    private List<AttachmentBizHandler> resolveHandlers(AttachmentBizType bizType, AttachmentStage stage) {
        return bizHandlerProvider.orderedStream()
                .filter(handler -> handler.supports(bizType, stage))
                .toList();
    }

    private String resolveObjectKey(Attachment attachment) {
        return StringUtils.hasText(attachment.getWatermarkedKey())
                ? attachment.getWatermarkedKey()
                : attachment.getObjectKey();
    }

    private void requireFile(MultipartFile file) {
        if (null == file || file.isEmpty()) {
            throw new ServiceException("附件内容不能为空");
        }
        String contentType = file.getContentType();
        if (!StringUtils.hasText(contentType) || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new ServiceException("仅支持图片格式的附件");
        }
    }

    private void requireMachineCode(AttachmentStage stage, String machineCode) {
        if (stage.isMachineCodeRequired() && !StringUtils.hasText(machineCode)) {
            throw new ServiceException(String.format("【%s】阶段照片必须携带机台水印内容", stage.name()));
        }
    }

    private void requireSupplement(AttachmentBizType bizType, String bizNo, String relatedOriginalNo, String reason) {
        if (!StringUtils.hasText(relatedOriginalNo)) {
            throw new ServiceException("补拍必须关联原照编号");
        }
        if (!StringUtils.hasText(reason)) {
            throw new ServiceException("补拍必须填写补拍原因");
        }
        if (reason.length() > 1000) {
            throw new ServiceException("补拍原因不能超过 1000 个字符");
        }
        Attachment original = attachmentRepository.findByAttachmentNo(relatedOriginalNo)
                .orElseThrow(() -> new ServiceException("补拍关联的原照不存在"));
        if (original.getBizType() != bizType || !original.getBizNo().equals(bizNo)) {
            throw new ServiceException("补拍关联的原照不属于同一业务单据");
        }
    }

    private StoredObject putObject(String objectKey, MultipartFile file) {
        try (InputStream input = file.getInputStream()) {
            return objectStorage.put(objectKey, input, file.getSize(), file.getContentType());
        } catch (IOException e) {
            log.error("读取上传文件失败，objectKey={}", objectKey, e);
            throw new ServiceException("附件内容无法读取，请重新上传");
        }
    }

    private Attachment save(Attachment attachment, String clientRecordId) {
        try {
            return attachmentRepository.saveAndFlush(attachment);
        } catch (DataIntegrityViolationException e) {
            if (null == clientRecordId) {
                throw e;
            }
            // 写入失败的事务必须回滚。下一次同编号重试再走上面的身份校验，避免重复记账。
            throw new BusinessConflictException("附件保存冲突，请使用原照片重试");
        }
    }

    private String buildObjectKey(AttachmentBizType bizType, String attachmentNo, String originalFilename) {
        String extension = "";
        if (StringUtils.hasText(originalFilename)) {
            int index = originalFilename.lastIndexOf('.');
            if (index >= 0 && index < originalFilename.length() - 1) {
                extension = originalFilename.substring(index).toLowerCase(Locale.ROOT);
            }
        }
        return String.format("attachment/%s/%s/%s%s", bizType.name().toLowerCase(Locale.ROOT),
                TimeUtil.todayText(), attachmentNo, extension);
    }

    private void recordAudit(Attachment attachment, String action) {
        auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.ATTACHMENT)
                .businessNo(attachment.getAttachmentNo())
                .action(action)
                .nextState(attachment.getSyncStatus().name())
                .targetRecord(attachment.getRelatedOriginalNo())
                .reason(attachment.getSupplementReason())
                .detail(JsonUtil.writeAsString(AttachmentDTO.of(attachment)))
                .build());
    }

    private LocalDateTime parseShotAt(String shotAt) {
        String value = requireText(shotAt, "拍摄时间不能为空");
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(value).atZoneSameInstant(TimeUtil.ZONE).toLocalDateTime();
            } catch (DateTimeParseException e) {
                throw new ServiceException("拍摄时间格式不正确，请使用 ISO-8601 时间格式");
            }
        }
    }

    private String requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new ServiceException(message);
        }
        return value.trim();
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
