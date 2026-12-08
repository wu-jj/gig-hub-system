package com.scxd.gig.attachment.entity;

import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.enums.AttachmentSyncStatus;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 照片与其他附件。
 * append-only：已确认的附件只允许追加补拍，不提供覆盖或删除入口；
 * 原图对象键与补拍关联关系一并保留，历史照片可追溯。
 */
@Getter
@Entity
@Table(name = "attachment")
public class Attachment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String attachmentNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AttachmentBizType bizType;

    @Column(nullable = false, length = 32)
    private String bizNo;

    private Integer roundNo;

    private Integer dispatchNo;

    private Integer purchaseVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AttachmentStage stage;

    @Column(length = 64)
    private String machineCode;

    @Column(nullable = false, length = 500)
    private String objectKey;

    @Column(length = 500)
    private String watermarkedKey;

    @Column(length = 100)
    private String contentType;

    private Long fileSize;

    private LocalDateTime shotAt;

    @Column(nullable = false)
    private LocalDateTime uploadedAt;

    @Column(nullable = false)
    private Long uploaderId;

    @Column(length = 200)
    private String uploaderSnapshot;

    @Column(length = 32)
    private String relatedOriginalNo;

    @Column(length = 1000)
    private String supplementReason;

    @Column(length = 64)
    private String clientRecordId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AttachmentSyncStatus syncStatus;

    @Column(length = 32)
    private String operationNo;

    @Column(updatable = false)
    private Long createdBy;

    @Column(updatable = false)
    private LocalDateTime createdTime;

    protected Attachment() {
    }

    /**
     * 生成一条已确认的附件记录。
     * 上传确认时间固定取服务器时间，拍摄时间另存，二者不互相替代。
     */
    public static Attachment confirmed(String attachmentNo,
                                       AttachmentBizType bizType,
                                       String bizNo,
                                       Integer roundNo,
                                       Integer dispatchNo,
                                       Integer purchaseVersion,
                                       AttachmentStage stage,
                                       String machineCode,
                                       String objectKey,
                                       String contentType,
                                       Long fileSize,
                                       LocalDateTime shotAt,
                                       String relatedOriginalNo,
                                       String supplementReason,
                                       String clientRecordId,
                                       String operationNo,
                                       OperatorContext operator) {
        LocalDateTime now = TimeUtil.now();
        Attachment attachment = new Attachment();
        attachment.attachmentNo = attachmentNo;
        attachment.bizType = bizType;
        attachment.bizNo = bizNo;
        attachment.roundNo = roundNo;
        attachment.dispatchNo = dispatchNo;
        attachment.purchaseVersion = purchaseVersion;
        attachment.stage = stage;
        attachment.machineCode = machineCode;
        attachment.objectKey = objectKey;
        attachment.contentType = contentType;
        attachment.fileSize = fileSize;
        attachment.shotAt = shotAt;
        attachment.uploadedAt = now;
        attachment.uploaderId = operator.userId();
        attachment.uploaderSnapshot = operator.snapshot();
        attachment.relatedOriginalNo = relatedOriginalNo;
        attachment.supplementReason = supplementReason;
        attachment.clientRecordId = clientRecordId;
        attachment.syncStatus = AttachmentSyncStatus.CONFIRMED;
        attachment.operationNo = operationNo;
        attachment.createdBy = operator.userId();
        attachment.createdTime = now;
        return attachment;
    }
}
