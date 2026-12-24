package com.scxd.gig.debug.access;

import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.enums.AttachmentSyncStatus;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.debug.enums.RoundReasonType;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.ClientType;
import com.scxd.gig.security.authorization.OperatorContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 工位照、产品照与反馈照允许追加多张。离线补传沿用拍摄时的派次和轮次，不自动改绑到新任务。 */
@Component
@RequiredArgsConstructor
public class DebugExecutionPhotoHandler implements AttachmentBizHandler {

    private final DebugOrderRepository orders;
    private final DebugRoundRepository rounds;
    private final AttachmentRepository attachments;

    @Override
    public boolean supports(AttachmentBizType bizType, AttachmentStage stage) {
        return bizType == AttachmentBizType.DEBUG
                && (stage == AttachmentStage.STATION || stage == AttachmentStage.PRODUCT
                || stage == AttachmentStage.FEEDBACK || stage == AttachmentStage.SUPPLEMENT);
    }

    @Override
    public void validate(AttachmentUploadCommand command, OperatorContext operator) {
        if (!operator.has(BizRole.DEBUGGER) || operator.workshopId() == null
                || !ClientType.APP.name().equals(operator.clientType()) || !operator.permissionCodes().contains(100401L)) {
            throw new ForbiddenException("仅本车间有上传权限的调试员可在 App 提交执行照");
        }
        if (command.roundNo() == null || command.roundNo() < 1 || command.dispatchNo() == null || command.dispatchNo() < 1) {
            throw new ServiceException("调试执行照必须指定当前派发批次和轮次");
        }
        DebugOrder order = orders.findByOrderNoAndWorkshopId(command.bizNo().trim(), operator.workshopId())
                .orElseThrow(() -> new ForbiddenException("调试单不存在或不属于本车间"));
        if (!operator.userId().equals(order.getCurrentAssigneeId())) {
            throw new ForbiddenException("仅当前被派调试员可上传执行照");
        }
        AttachmentStage stage = AttachmentStage.of(command.stage());
        boolean supplement = stage == AttachmentStage.SUPPLEMENT;
        if (!command.dispatchNo().equals(order.getCurrentDispatchNo())
                || !command.roundNo().equals(order.getCurrentRoundNo())) {
            throw new BusinessConflictException("调试单状态、派发批次或轮次已变更，请刷新后核对");
        }
        if (supplement) {
            stage = originalStage(command, operator, order);
        }
        boolean feedback = stage == AttachmentStage.FEEDBACK;
        if (feedback && !operator.permissionCodes().contains(100105L)) {
            throw new ForbiddenException("提交反馈照需要现场准备反馈权限");
        }
        boolean afterSubmission = supplement && !feedback && order.getStatus() == DebugOrderStatus.WAIT_INSPECT;
        if (!order.getStatus().isExecuting() && !afterSubmission
                && !(feedback && order.getStatus() == DebugOrderStatus.WAIT_ACCEPT)) {
            throw new BusinessConflictException("当前调试单状态不允许上传该阶段照片");
        }
        if (stage == AttachmentStage.STATION && (!supplement || command.machineCode() != null)
                && !order.matchesStationCode(command.machineCode())) {
            throw new ServiceException("工位照的机台水印与调试单不一致");
        }
        DebugRound round = rounds.findForUpdateByOrderNoAndRoundNo(order.getOrderNo(), command.roundNo())
                .orElseThrow(() -> new BusinessConflictException("当前调试轮次不存在"));
        if (supplement && stage == AttachmentStage.STATION && round.getReasonType() != RoundReasonType.FIRST) {
            throw new BusinessConflictException("仅首轮允许补拍工位照");
        }
        if (round.isSubmitted() != afterSubmission || round.isJudged()) {
            throw new BusinessConflictException("当前轮已送检或判定，不能再上传执行照");
        }
    }

    /** 通用上传已校验同单和补拍原因。只允许追加本人本批本轮的原照，检验佐证纠错走新判定轮。 */
    private AttachmentStage originalStage(AttachmentUploadCommand command, OperatorContext operator, DebugOrder order) {
        Attachment original = attachments.findByAttachmentNo(command.relatedOriginalNo().trim())
                .orElseThrow(() -> new ServiceException("补拍关联的原照不存在"));
        if (original.getStage() != AttachmentStage.FEEDBACK && original.getStage() != AttachmentStage.STATION
                && original.getStage() != AttachmentStage.PRODUCT) {
            throw new ServiceException("调试补拍只能关联工位照、产品照或反馈照");
        }
        // 旧版补拍未单独提交机台号，始终核对原工位照的机台。
        if (original.getStage() == AttachmentStage.STATION && !order.matchesStationCode(original.getMachineCode())) {
            throw new ServiceException("原工位照的机台与调试单不一致");
        }
        if (!operator.userId().equals(original.getUploaderId())) {
            throw new ForbiddenException("只能补拍本人上传的调试照片");
        }
        if (original.getSyncStatus() != AttachmentSyncStatus.CONFIRMED
                || !command.roundNo().equals(original.getRoundNo())
                || !command.dispatchNo().equals(original.getDispatchNo())) {
            throw new BusinessConflictException("补拍原照必须是当前派发批次和轮次的已确认照片");
        }
        return original.getStage();
    }

    @Override
    public void onConfirmed(Attachment attachment, OperatorContext operator) {
        // 上传只追加凭证，送检仍由调试员主动提交。
    }
}
