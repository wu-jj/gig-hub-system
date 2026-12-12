package com.scxd.gig.attachment.access;

import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.security.authorization.OperatorContext;

/**
 * 附件业务联动处理器。
 *
 * <p>由各业务模块实现，用于把「照片上传成功」与「业务事实成立」绑定：
 * 存储前先按业务状态校验（阶段不适合当前角色、旧批次或旧轮次补传直接拒绝，不产生孤立文件），
 * 服务器确认后再由业务模块追加自己的时间与状态记录。</p>
 *
 * <p>未实现处理器的业务类型与阶段不做额外联动，仅保留附件记录本身。</p>
 */
public interface AttachmentBizHandler {

    /**
     * 是否处理该业务类型与阶段组合。
     */
    boolean supports(AttachmentBizType bizType, AttachmentStage stage);

    /**
     * 上传前校验。校验不通过时抛出业务异常，不产生对象存储文件与附件记录。
     */
    void validate(AttachmentUploadCommand command, OperatorContext operator);

    /** 每轮限一张的阶段须在 validate 中先锁定业务轮次，保证首张上传也能串行判断。 */
    default boolean singlePerRound() {
        return false;
    }

    /**
     * 附件确认后的业务联动。与附件记录处于同一事务，附件回滚时业务联动一并回滚。
     */
    void onConfirmed(Attachment attachment, OperatorContext operator);
}
