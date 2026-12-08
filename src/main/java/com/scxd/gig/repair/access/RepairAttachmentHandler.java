package com.scxd.gig.repair.access;

import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Objects;

/**
 * 维修照片业务联动处理器。
 *
 * <p>到岗照与完工照是业务事实的凭证：上传前按当前状态、轮次与被派人校验，
 * 旧轮次或非当前维修员的补传直接拒绝；服务器确认后记录本轮首次到岗或完工时间。
 * 追加照片不修改首次时间，完工照上传也不等同于主任确认成功。</p>
 */
@Component
@RequiredArgsConstructor
public class RepairAttachmentHandler implements AttachmentBizHandler {

    private final RepairOrderRepository repairOrderRepository;

    private final RepairRoundRepository repairRoundRepository;

    private final RepairWaitRecordRepository repairWaitRecordRepository;

    private final AuditService auditService;

    @Override
    public boolean supports(AttachmentBizType bizType, AttachmentStage stage) {
        return AttachmentBizType.REPAIR == bizType
                && (AttachmentStage.ARRIVAL == stage || AttachmentStage.COMPLETION == stage);
    }

    @Override
    public void validate(AttachmentUploadCommand command, OperatorContext operator) {
        RepairOrder order = requireOrder(command.bizNo());
        if (!Objects.equals(order.getAssigneeId(), operator.userId())) {
            throw new ForbiddenException("只有被派维修员可以上传本单到岗照或完工照");
        }
        if (null == command.roundNo()) {
            throw new ServiceException("维修到岗照与完工照必须指定所属轮次");
        }
        if (!Objects.equals(order.getCurrentRoundNo(), command.roundNo())) {
            throw new BusinessConflictException("维修轮次已变更，旧轮次照片不能补传，请刷新后重试");
        }
        RepairRound round = requireRound(order.getRepairNo(), command.roundNo());

        if (AttachmentStage.ARRIVAL == AttachmentStage.of(command.stage())) {
            if (RepairOrderStatus.REPAIRING != order.getStatus() && RepairOrderStatus.REWORKING != order.getStatus()) {
                throw new BusinessConflictException("当前状态不允许上传到岗照");
            }
            return;
        }
        if (RepairOrderStatus.REPAIRING != order.getStatus()) {
            throw new BusinessConflictException("当前状态不允许上传完工照，采购中需先结束待料或说明原因恢复维修");
        }
        if (!round.isArrived()) {
            throw new ServiceException("本轮尚未到岗，不能上传完工照");
        }
        if (!repairWaitRecordRepository
                .findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(order.getRepairNo()).isEmpty()) {
            throw new BusinessConflictException("存在未结束的待料区间，需先领用或说明原因恢复维修后才能完工");
        }
    }

    @Override
    public void onConfirmed(Attachment attachment, OperatorContext operator) {
        RepairOrder order = requireOrder(attachment.getBizNo());
        RepairRound round = requireRound(order.getRepairNo(), attachment.getRoundNo());
        LocalDateTime now = TimeUtil.now();
        String previousState = order.getStatus().name();

        if (AttachmentStage.ARRIVAL == attachment.getStage()) {
            if (round.isArrived()) {
                return;
            }
            round.markArrived(now);
            repairRoundRepository.save(round);
            if (RepairOrderStatus.REWORKING == order.getStatus()) {
                order.resumeRepairing();
                order.touch(operator.userId(), now);
                repairOrderRepository.save(order);
            }
            recordEvent(order, attachment, previousState, now);
            return;
        }
        if (round.isFinished()) {
            return;
        }
        round.markFinished(now);
        repairRoundRepository.save(round);
        recordEvent(order, attachment, previousState, now);
    }

    private void recordEvent(RepairOrder order, Attachment attachment, String previousState, LocalDateTime occurredAt) {
        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR)
                .businessNo(order.getRepairNo())
                .action(attachment.getStage().name())
                .previousState(previousState)
                .nextState(order.getStatus().name())
                .targetRecord(attachment.getAttachmentNo())
                .detail(JsonUtil.writeAsString(Map.of(
                        "roundNo", attachment.getRoundNo(),
                        "attachmentNo", attachment.getAttachmentNo(),
                        "shotAt", String.valueOf(attachment.getShotAt()))))
                .occurredAt(occurredAt)
                .build());
        if (null == event) {
            throw new ServiceException("维修照片事件登记失败");
        }
    }

    private RepairOrder requireOrder(String repairNo) {
        if (!StringUtils.hasText(repairNo)) {
            throw new ServiceException("业务单号不能为空");
        }
        return repairOrderRepository.findByRepairNo(repairNo.trim())
                .orElseThrow(() -> new ServiceException("维修单不存在"));
    }

    private RepairRound requireRound(String repairNo, Integer roundNo) {
        return repairRoundRepository.findByRepairNoAndRoundNo(repairNo, roundNo)
                .orElseThrow(() -> new ServiceException("维修轮次不存在"));
    }
}
