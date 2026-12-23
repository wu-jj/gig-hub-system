package com.scxd.gig.repair.access;

import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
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

    private final AttachmentRepository attachmentRepository;

    private final RepairWorkflowAccess workflowAccess;

    private final RepairAssignmentRepository assignments;

    @Override
    public boolean supports(AttachmentBizType bizType, AttachmentStage stage) {
        // 接管维修单的所有阶段，非维修照片必须显式拒绝，不能绕过业务校验。
        return AttachmentBizType.REPAIR == bizType;
    }

    @Override
    public void validate(AttachmentUploadCommand command, OperatorContext operator) {
        RepairOrder order = requireOrder(command.bizNo());
        if (order.getStatus().isTerminal()) {
            throw new BusinessConflictException("已结单或作废的维修单不能追加照片");
        }
        if (!Objects.equals(order.getCurrentRoundNo(), command.roundNo())) {
            throw new BusinessConflictException("请指定当前维修轮次，旧轮次照片不能补传");
        }
        if (!operator.permissionCodes().contains(100401L) || operator.isAdmin()
                || !Objects.equals(operator.workshopId(), order.getWorkshopId())) {
            throw new ForbiddenException("当前账号无权上传该维修单的照片");
        }
        RepairRound round = requireRound(order.getRepairNo(), command.roundNo());
        AttachmentStage stage = AttachmentStage.of(command.stage());
        if (stage.isSupplement()) {
            stage = originalStage(command, operator, order);
        }
        switch (stage) {
            case FAULT -> {
                if (!operator.has(BizRole.WORKSHOP_DIRECTOR) || !operator.permissionCodes().contains(100201L)) {
                    throw new ForbiddenException("仅本车间具有报修派工权限的主任可以提交故障照");
                }
            }
            case CONFIRM -> {
                if (order.getStatus() != RepairOrderStatus.WAIT_CONFIRM || round.isConfirmed()) {
                    throw new BusinessConflictException("仅待验收的当前轮次可以上传确认照");
                }
                workflowAccess.requireManager(operator, order, 100204L);
            }
            case ARRIVAL, COMPLETION -> validateWorkerPhoto(command, operator, order, round, stage);
            default -> throw new ServiceException("该照片阶段不适用于维修单");
        }
    }

    /** 补拍只追加本人本轮的原图。关联字段和阶段由服务端原记录确定，不接受补拍链。 */
    private AttachmentStage originalStage(AttachmentUploadCommand command, OperatorContext operator, RepairOrder order) {
        if (!StringUtils.hasText(command.relatedOriginalNo()) || !StringUtils.hasText(command.supplementReason())) {
            throw new ServiceException("补拍必须关联原照并填写原因");
        }
        Attachment original = attachmentRepository.findByAttachmentNo(command.relatedOriginalNo().trim())
                .filter(item -> item.getBizType() == AttachmentBizType.REPAIR)
                .filter(item -> order.getRepairNo().equals(item.getBizNo()))
                .filter(item -> order.getCurrentRoundNo().equals(item.getRoundNo()))
                .filter(item -> operator.userId().equals(item.getUploaderId()))
                .filter(item -> item.getStage() != AttachmentStage.SUPPLEMENT)
                .orElseThrow(() -> new ForbiddenException("只能补拍本人在本工单当前轮次提交的原照"));
        if (!Objects.equals(original.getDispatchNo(), command.dispatchNo())) {
            throw new BusinessConflictException("补拍必须沿用原照的派工批次，请刷新后重新选择");
        }
        return original.getStage();
    }

    /** 当前主修接单或返工后可直接拍到岗照。补拍、完工照不能触发开工。 */
    private void validateWorkerPhoto(AttachmentUploadCommand command, OperatorContext operator, RepairOrder order,
                                     RepairRound round, AttachmentStage stage) {
        if (!operator.has(BizRole.REPAIRER) || !"APP".equals(operator.clientType())
                || !Objects.equals(order.getAssigneeId(), operator.userId())) {
            throw new ForbiddenException("仅当前主修可以使用 App 上传到岗照或完工照");
        }
        boolean starting = order.getStatus().awaitingStart() && AttachmentStage.of(command.stage()) == AttachmentStage.ARRIVAL;
        if (!starting && RepairOrderStatus.REPAIRING != order.getStatus()) {
            throw new BusinessConflictException("请先接单并提交本轮到岗照，待料或协调中需先恢复维修");
        }
        RepairAssignment item = requireMain(order, command.dispatchNo());
        if (starting && !workflowAccess.actions(operator, order, List.of(item), false, false, false)
                .contains("START")) {
            throw new ForbiddenException("当前账号没有本批次的开工权限");
        }
        if (stage == AttachmentStage.ARRIVAL) {
            if (!StringUtils.hasText(command.machineCode())
                    || !Objects.equals(order.getMachineCode(), command.machineCode().trim())) {
                throw new ServiceException("到岗照的机台或工位水印与工单不一致");
            }
            return;
        }
        if (!round.isArrived()) {
            throw new ServiceException("本轮尚未到岗，不能上传完工照");
        }
        if (hasOpenWait(order)) {
            throw new BusinessConflictException("存在未结束的待料区间，需先领用或说明原因恢复维修后才能完工");
        }
    }

    private boolean hasOpenWait(RepairOrder order) {
        return !repairWaitRecordRepository
                .findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(order.getRepairNo()).isEmpty();
    }

    /** 即使同一人再次接手同一轮，也不能把上一个批次拍摄的照片用于本次开工。 */
    private RepairAssignment requireMain(RepairOrder order, Integer dispatchNo) {
        if (order.getCurrentAssignmentId() == null || dispatchNo == null && order.getStatus().awaitingStart()) {
            throw new BusinessConflictException("缺少当前主修批次，请刷新维修单后重新拍到岗照");
        }
        RepairAssignment current = assignments.findForUpdateById(order.getCurrentAssignmentId())
                .filter(item -> order.getRepairNo().equals(item.getRepairNo()))
                .filter(item -> order.getCurrentRoundNo().equals(item.getRoundNo()))
                .filter(item -> "MAIN".equals(item.getParticipantRole()) && "ACTIVE".equals(item.getStatus()))
                .filter(item -> Objects.equals(item.getEmployeeId(), order.getAssigneeId()))
                .filter(item -> dispatchNo == null || dispatchNo.equals(item.getAssignmentNo()))
                .orElseThrow(() -> new BusinessConflictException("主修批次已变更，请刷新维修单后重新拍照"));
        // 旧版在手动开工后才允许拍照。仅在该员工本轮只担任过一次主修时能确定归属。
        if (dispatchNo == null && (current.getStartedAt() == null || !assignments.lockOtherMainAssignments(
                order.getRepairNo(), order.getCurrentRoundNo(), order.getAssigneeId(), current.getId()).isEmpty())) {
            throw new BusinessConflictException("旧照片无法确认所属派工批次，请使用当前版本重新拍照");
        }
        return current;
    }

    @Override
    public void onConfirmed(Attachment attachment, OperatorContext operator) {
        // 故障照、验收照和补拍都有独立的附件流水，不触发首次到岗或完工计时。
        if (attachment.getStage() != AttachmentStage.ARRIVAL && attachment.getStage() != AttachmentStage.COMPLETION) {
            return;
        }
        RepairOrder order = requireOrder(attachment.getBizNo());
        RepairRound round = requireRound(order.getRepairNo(), attachment.getRoundNo());
        LocalDateTime now = attachment.getUploadedAt();
        String previousState = order.getStatus().name();

        if (AttachmentStage.ARRIVAL == attachment.getStage()) {
            // 文件和附件记录都成功后才开工。批次可因改派重开，轮次工时只取首次确认时间。
            boolean starting = order.getStatus().awaitingStart();
            if (starting) {
                RepairAssignment item = requireMain(order, attachment.getDispatchNo());
                order.startRepair(item, hasOpenWait(order), now);
                order.touch(operator.userId(), now);
                repairOrderRepository.save(order);
            }
            if (!round.isArrived()) {
                round.markArrived(now);
                repairRoundRepository.save(round);
            } else if (!starting) {
                return;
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
        return repairOrderRepository.lockByRepairNo(repairNo.trim())
                .orElseThrow(() -> new ServiceException("维修单不存在"));
    }

    private RepairRound requireRound(String repairNo, Integer roundNo) {
        return repairRoundRepository.findForUpdateByRepairNoAndRoundNo(repairNo, roundNo)
                .orElseThrow(() -> new ServiceException("维修轮次不存在"));
    }
}
