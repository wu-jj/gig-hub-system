package com.scxd.gig.attachment.repository;

import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

/**
 * 附件仓储。
 * 只提供查询与新增，不暴露任何修改或删除已确认附件的方法。
 */
public interface AttachmentRepository extends JpaRepository<Attachment, Long> {

    Optional<Attachment> findByAttachmentNo(String attachmentNo);

    /**
     * 弱网重传去重：同一业务类型下客户端记录号唯一。
     */
    Optional<Attachment> findByBizTypeAndClientRecordId(AttachmentBizType bizType, String clientRecordId);

    /** 取得轮次锁后使用当前读，避免沿用上传前车间鉴权时的旧快照。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Attachment> findFirstByBizTypeAndBizNoAndStageAndRoundNo(
            AttachmentBizType bizType, String bizNo, AttachmentStage stage, Integer roundNo);

    List<Attachment> findByBizTypeAndBizNoOrderByUploadedAtAscIdAsc(AttachmentBizType bizType, String bizNo);

    List<Attachment> findByBizTypeAndBizNoAndStageOrderByUploadedAtAscIdAsc(AttachmentBizType bizType,
                                                                            String bizNo,
                                                                            AttachmentStage stage);

    List<Attachment> findByBizTypeAndBizNoAndRoundNoOrderByUploadedAtAscIdAsc(AttachmentBizType bizType,
                                                                              String bizNo,
                                                                              Integer roundNo);

    /**
     * 按阶段与派发批次查询，用于校验「本批次凭证是否齐全」。
     */
    List<Attachment> findByBizTypeAndBizNoAndStageAndDispatchNoOrderByUploadedAtAscIdAsc(AttachmentBizType bizType,
                                                                                         String bizNo,
                                                                                         AttachmentStage stage,
                                                                                         Integer dispatchNo);

    /**
     * 按阶段与调试轮次查询，用于校验「本轮凭证是否齐全」，旧轮照片不能顶替本轮新照。
     */
    List<Attachment> findByBizTypeAndBizNoAndStageAndRoundNoOrderByUploadedAtAscIdAsc(AttachmentBizType bizType,
                                                                                      String bizNo,
                                                                                      AttachmentStage stage,
                                                                                      Integer roundNo);
}
