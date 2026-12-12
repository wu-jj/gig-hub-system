package com.scxd.gig.debug.access;

import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.OperatorContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 检验佐证由本轮领取人选填，领取、判定和轮次均以服务端记录为准。 */
@Component
@RequiredArgsConstructor
public class DebugEvidenceHandler implements AttachmentBizHandler {

    private final DebugRoundRepository rounds;

    @Override
    public boolean supports(AttachmentBizType bizType, AttachmentStage stage) {
        return bizType == AttachmentBizType.DEBUG && stage == AttachmentStage.EVIDENCE;
    }

    @Override
    public boolean singlePerRound() {
        return true;
    }

    @Override
    public void validate(AttachmentUploadCommand command, OperatorContext operator) {
        if (!operator.has(BizRole.INSPECTOR)) {
            throw new ForbiddenException("仅检验员可上传检验佐证照");
        }
        if (command.roundNo() == null || command.roundNo() < 1) {
            throw new ServiceException("检验佐证照必须指定调试轮次");
        }
        DebugRound round = rounds.lockCurrentInspection(command.bizNo().trim(), command.roundNo(), command.dispatchNo())
                .orElseThrow(() -> new BusinessConflictException("待检工单、轮次或派次已变更，请刷新后重试"));
        if (!round.isSubmitted() || round.isJudged()) {
            throw new BusinessConflictException("仅本轮已送检且未判定时可上传检验佐证照");
        }
        if (!round.isClaimed() || !round.getClaimedBy().equals(operator.userId())) {
            throw new ForbiddenException("只有当前轮领取人可以上传检验佐证照");
        }
    }

    @Override
    public void onConfirmed(Attachment attachment, OperatorContext operator) {
        // 佐证仅供判定时查阅，上传本身不改变检验结论。
    }
}
