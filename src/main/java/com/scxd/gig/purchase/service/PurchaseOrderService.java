package com.scxd.gig.purchase.service;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.enums.AttachmentSyncStatus;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.MessageType;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.purchase.command.PurchaseApplyCommand;
import com.scxd.gig.purchase.command.PurchaseApproveCommand;
import com.scxd.gig.purchase.command.PurchaseArriveCommand;
import com.scxd.gig.purchase.command.PurchaseDetailCommand;
import com.scxd.gig.purchase.command.PurchaseItemCommand;
import com.scxd.gig.purchase.command.PurchaseProcureCommand;
import com.scxd.gig.purchase.command.PurchaseReceiveCommand;
import com.scxd.gig.purchase.command.query.PurchaseQueryCommand;
import com.scxd.gig.purchase.dto.PurchaseActionResult;
import com.scxd.gig.purchase.dto.PurchaseItemDTO;
import com.scxd.gig.purchase.dto.PurchaseOrderDTO;
import com.scxd.gig.purchase.dto.PurchaseOrderDetailDTO;
import com.scxd.gig.purchase.dto.PurchasePeopleDTO;
import com.scxd.gig.purchase.entity.PurchaseItem;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseApprovalResult;
import com.scxd.gig.purchase.enums.PurchaseOrderStatus;
import com.scxd.gig.purchase.repository.PurchaseItemRepository;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.entity.RepairWaitRecord;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.security.authorization.WorkOrderPermissions;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 采购支线服务。
 *
 * <p>申请、审批、采购登记、到货与领用在同一事务内完成状态、幂等、审计、通知与待办：
 * 动作回滚时一并回滚，不会出现「单据已变但流水缺失」或「业务未成但已通知」的中间态。</p>
 *
 * <p>采购子状态独立演进：驳回本身不代表维修已恢复，只有领用或说明原因恢复才结束待料。
 * 提交缺料申请即开始等待；多采购组的等待区间各自记录，统计时取并集。</p>
 *
 * <p>同一版本只产生一次有效审批决定，任一审批人首个有效决定即生效；
 * 驳回后重提沿用原采购组并递增版本，旧版本明细与驳回原因保持不变。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseOrderService {

    private static final String ACTION_APPLY = "PURCHASE_APPLY";

    private static final String ACTION_APPROVE = "PURCHASE_APPROVE";

    private static final String ACTION_PROCURE = "PURCHASE_PROCURE";

    private static final String ACTION_ARRIVE = "PURCHASE_ARRIVE";

    private static final String ACTION_RECEIVE = "PURCHASE_RECEIVE";

    private final PurchaseOrderRepository purchaseOrderRepository;

    private final PurchaseItemRepository purchaseItemRepository;

    private final RepairOrderRepository repairOrderRepository;

    private final RepairRoundRepository repairRoundRepository;

    private final RepairWaitRecordRepository repairWaitRecordRepository;

    private final AttachmentRepository attachmentRepository;

    private final UserRepository userRepository;

    private final SequenceService sequenceService;

    private final CurrentOperatorService currentOperatorService;

    private final IdempotencyService idempotencyService;

    private final AuditService auditService;

    private final NotificationService notificationService;

    // ------------------------------------------------------------------
    // 采购申请与驳回后重提
    // ------------------------------------------------------------------

    /**
     * 提交采购申请或驳回后重提新版本：生成采购号与版本，维修单进入采购中并开始待料。
     */
    @Transactional
    public PurchaseActionResult apply(PurchaseApplyCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireRepairer(operator);
        return idempotencyService.execute(command.requestId(), ACTION_APPLY, PurchaseActionResult.class,
                () -> doApply(command, operator));
    }

    private PurchaseActionResult doApply(PurchaseApplyCommand command, OperatorContext operator) {
        RepairOrder repair = requireRepairOrder(command.repairNo());
        requireWorkshopScope(operator, repair.getWorkshopId());
        requireAssignee(repair, operator);
        requireCurrentRound(repair, command.roundNo());
        requireRepairActive(repair);
        if (RepairOrderStatus.REPAIRING != repair.getStatus() && RepairOrderStatus.PURCHASING != repair.getStatus()) {
            throw new BusinessConflictException("仅维修中或采购中可发起采购申请");
        }
        RepairRound round = requireRound(repair.getRepairNo(), repair.getCurrentRoundNo());
        if (!round.isArrived()) {
            throw new ServiceException("本轮尚未到岗，不能发起采购申请");
        }
        if (round.isFinished()) {
            throw new BusinessConflictException("本轮已完工，不能再发起采购申请");
        }
        if (round.isConfirmRequested()) {
            throw new BusinessConflictException("本轮已请求主任到场确认，不能再发起采购申请");
        }

        LocalDateTime now = TimeUtil.now();
        String previousPurchaseNo = normalize(command.previousPurchaseNo());
        String groupNo;
        Integer version;
        if (null == previousPurchaseNo) {
            groupNo = sequenceService.nextGroupNo();
            version = 1;
        } else {
            PurchaseOrder previous = requirePurchaseOrder(previousPurchaseNo);
            requireWorkshopScope(operator, previous.getWorkshopId());
            if (!Objects.equals(previous.getRepairNo(), repair.getRepairNo())) {
                throw new ServiceException("重提版本必须关联同一维修单");
            }
            if (!Objects.equals(previous.getCurrentReceiverId(), operator.userId())) {
                throw new ForbiddenException("只有当前领用责任人可以重提新版本");
            }
            if (PurchaseOrderStatus.REJECTED != previous.getStatus()) {
                throw new BusinessConflictException("只有已驳回版本可以重提新版本");
            }
            groupNo = previous.getGroupNo();
            version = previous.getVersion() + 1;
        }

        String purchaseNo = sequenceService.nextPurchaseNo();
        PurchaseOrder order = PurchaseOrder.submitted(purchaseNo, groupNo, version, previousPurchaseNo,
                repair.getRepairNo(), repair.getFactoryId(), repair.getWorkshopId(),
                operator.userId(), operator.snapshot(), now);
        PurchaseOrder saved = saveNewVersion(order);
        List<PurchaseItem> items = purchaseItemRepository.saveAll(buildItems(purchaseNo, command.items()));

        String previousRepairState = repair.getStatus().name();
        repair.transition(RepairOrderStatus.PURCHASING, null, now);
        repair.touch(operator.userId(), now);
        repairOrderRepository.save(repair);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.PURCHASE)
                .businessNo(purchaseNo)
                .action(null == previousPurchaseNo ? "APPLY" : "RESUBMIT")
                .nextState(saved.getStatus().name())
                .targetRecord(previousPurchaseNo)
                .reason(normalize(command.remark()))
                .detail(JsonUtil.writeAsString(purchaseDetail(groupNo, version, previousPurchaseNo,
                        repair.getRepairNo(), repair.getCurrentRoundNo(), items.size())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        repairWaitRecordRepository.save(RepairWaitRecord.of(repair.getRepairNo(), repair.getCurrentRoundNo(),
                purchaseNo, now, operator.userId(), event.getOperationNo()));

        auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR)
                .businessNo(repair.getRepairNo())
                .action("WAIT_START")
                .previousState(previousRepairState)
                .nextState(repair.getStatus().name())
                .targetRecord(purchaseNo)
                .detail(JsonUtil.writeAsString(purchaseDetail(groupNo, version, previousPurchaseNo,
                        repair.getRepairNo(), repair.getCurrentRoundNo(), items.size())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        List<Long> approvers = approverIds(repair.getWorkshopId());
        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(approvers)
                .type(MessageType.PURCHASE_APPLY)
                .title(String.format("采购申请 %s 待审批", purchaseNo))
                .summary(String.format("采购组 %s 第 %d 版，维修单 %s，物品 %d 项",
                        groupNo, version, repair.getRepairNo(), items.size()))
                .bizType(AuditBusinessType.PURCHASE)
                .bizNo(purchaseNo)
                .roundNo(repair.getCurrentRoundNo())
                .version(version)
                .build());
        approvers.forEach(approverId -> notificationService.openTodo(new TodoCommand(approverId,
                TodoType.PURCHASE_APPROVAL, AuditBusinessType.PURCHASE, purchaseNo)));

        return PurchaseActionResult.of(saved, repair.getStatus().name(), event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 任一审批
    // ------------------------------------------------------------------

    /**
     * 任一审批人批准或驳回：首个有效决定即生效，另一人只可查看结果。
     * 驳回不恢复维修，待料区间继续，直至领用或说明原因恢复。
     */
    @Transactional
    public PurchaseActionResult approve(PurchaseApproveCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireApprover(operator);
        return idempotencyService.execute(command.requestId(), ACTION_APPROVE, PurchaseActionResult.class,
                () -> doApprove(command, operator));
    }

    private PurchaseActionResult doApprove(PurchaseApproveCommand command, OperatorContext operator) {
        PurchaseOrder order = requirePurchaseOrder(command.purchaseNo());
        requireWorkshopScope(operator, order.getWorkshopId());
        requireVersion(order, command.businessVersion());
        if (PurchaseOrderStatus.PENDING_APPROVAL != order.getStatus()) {
            throw new BusinessConflictException("该版本已产生审批决定，不能重复审批");
        }
        RepairOrder repair = requireRepairOrder(order.getRepairNo());
        requireRepairActive(repair);

        PurchaseApprovalResult result = PurchaseApprovalResult.of(command.result());
        String reason = PurchaseApprovalResult.REJECTED == result
                ? requireText(command.reason(), "驳回必须填写原因")
                : normalize(command.reason());
        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();

        order.approve(result, reason, operator.userId(), operator.snapshot(), now);
        order.touch(operator.userId(), now);
        PurchaseOrder saved = purchaseOrderRepository.save(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.PURCHASE)
                .businessNo(order.getPurchaseNo())
                .action(PurchaseApprovalResult.APPROVED == result ? "APPROVE" : "REJECT")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(reason)
                .detail(JsonUtil.writeAsString(purchaseDetail(order.getGroupNo(), order.getVersion(),
                        order.getPreviousPurchaseNo(), order.getRepairNo(), repair.getCurrentRoundNo(), null)))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        notificationService.closeTodos(TodoType.PURCHASE_APPROVAL, order.getPurchaseNo(), TodoStatus.DONE);

        List<Long> recipients = new ArrayList<>(approverIds(order.getWorkshopId()));
        recipients.add(order.getRequesterId());
        if (order.getCurrentReceiverId() != null) {
            recipients.add(order.getCurrentReceiverId());
        }
        recipients.remove(operator.userId());
        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(recipients)
                .type(MessageType.PURCHASE_APPROVAL_RESULT)
                .title(String.format("采购申请 %s 已%s", order.getPurchaseNo(),
                        PurchaseApprovalResult.APPROVED == result ? "批准" : "驳回"))
                .summary(PurchaseApprovalResult.APPROVED == result
                        ? String.format("采购组 %s 第 %d 版已批准，等待维修主管登记采购",
                        order.getGroupNo(), order.getVersion())
                        : String.format("驳回原因：%s", reason))
                .bizType(AuditBusinessType.PURCHASE)
                .bizNo(order.getPurchaseNo())
                .roundNo(repair.getCurrentRoundNo())
                .version(order.getVersion())
                .build());

        return PurchaseActionResult.of(saved, repair.getStatus().name(), event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 登记采购
    // ------------------------------------------------------------------

    /**
     * 维修主管登记采购：记录采购开始、经办人与说明，进入采购中。
     */
    @Transactional
    public PurchaseActionResult procure(PurchaseProcureCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireSupervisor(operator);
        return idempotencyService.execute(command.requestId(), ACTION_PROCURE, PurchaseActionResult.class,
                () -> doProcure(command, operator));
    }

    private PurchaseActionResult doProcure(PurchaseProcureCommand command, OperatorContext operator) {
        PurchaseOrder order = requirePurchaseOrder(command.purchaseNo());
        requireWorkshopScope(operator, order.getWorkshopId());
        requireVersion(order, command.businessVersion());
        if (PurchaseOrderStatus.APPROVED != order.getStatus()) {
            throw new BusinessConflictException("仅已批准版本可登记采购");
        }
        RepairOrder repair = requireRepairOrder(order.getRepairNo());
        requireRepairActive(repair);

        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        order.procure(operator.userId(), operator.snapshot(), now, normalize(command.description()));
        order.touch(operator.userId(), now);
        PurchaseOrder saved = purchaseOrderRepository.save(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.PURCHASE)
                .businessNo(order.getPurchaseNo())
                .action("PROCURE")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(normalize(command.description()))
                .detail(JsonUtil.writeAsString(purchaseDetail(order.getGroupNo(), order.getVersion(),
                        order.getPreviousPurchaseNo(), order.getRepairNo(), repair.getCurrentRoundNo(), null)))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        return PurchaseActionResult.of(saved, repair.getStatus().name(), event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 登记到货
    // ------------------------------------------------------------------

    /**
     * 维修主管登记到货：必须已有至少一张到货凭证，登记后通知原维修员领用。
     */
    @Transactional
    public PurchaseActionResult arrive(PurchaseArriveCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireSupervisor(operator);
        return idempotencyService.execute(command.requestId(), ACTION_ARRIVE, PurchaseActionResult.class,
                () -> doArrive(command, operator));
    }

    private PurchaseActionResult doArrive(PurchaseArriveCommand command, OperatorContext operator) {
        PurchaseOrder order = requirePurchaseOrder(command.purchaseNo());
        requireWorkshopScope(operator, order.getWorkshopId());
        requireVersion(order, command.businessVersion());
        if (PurchaseOrderStatus.PROCURING != order.getStatus()) {
            throw new BusinessConflictException("仅采购中版本可登记到货");
        }
        RepairOrder repair = requireRepairOrder(order.getRepairNo());
        requireRepairActive(repair);

        List<Attachment> arrivedPhotos = attachmentRepository
                .findByBizTypeAndBizNoAndStageOrderByUploadedAtAscIdAsc(AttachmentBizType.PURCHASE,
                        order.getPurchaseNo(), AttachmentStage.ARRIVED);
        if (!hasArrivalPhoto(order, arrivedPhotos)) {
            throw new ServiceException("登记到货前必须至少上传一张本版本的到货凭证");
        }

        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        order.arrive(operator.userId(), operator.snapshot(), now);
        order.touch(operator.userId(), now);
        PurchaseOrder saved = purchaseOrderRepository.save(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.PURCHASE)
                .businessNo(order.getPurchaseNo())
                .action("ARRIVE")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(normalize(command.remark()))
                .detail(JsonUtil.writeAsString(arrivalDetail(order, repair, arrivedPhotos.size())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        // 交接空档不向离岗员工发送领用待办；下次改派由维修事务补发。
        if (order.getCurrentReceiverId() != null) {
            notificationService.notify(NotifyCommand.builder()
                    .eventNo(event.getOperationNo())
                    .recipientIds(List.of(order.getCurrentReceiverId()))
                    .type(MessageType.PURCHASE_ARRIVED)
                    .title(String.format("采购单 %s 已到货", order.getPurchaseNo()))
                    .summary(String.format("采购组 %s 第 %d 版物品已到货，请确认领用",
                            order.getGroupNo(), order.getVersion()))
                    .bizType(AuditBusinessType.PURCHASE)
                    .bizNo(order.getPurchaseNo())
                    .roundNo(repair.getCurrentRoundNo())
                    .version(order.getVersion())
                    .build());
            notificationService.openTodo(new TodoCommand(order.getCurrentReceiverId(), TodoType.PURCHASE_RECEIVE,
                    AuditBusinessType.PURCHASE, order.getPurchaseNo()));
        }

        return PurchaseActionResult.of(saved, repair.getStatus().name(), event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 确认领用
    // ------------------------------------------------------------------

    /**
     * 当前负责维修员本人确认领用：结束本轮本版本及同组此前驳回版本的待料区间；
     * 同一维修单不再有未结束待料时恢复维修中，否则保持采购中。
     */
    @Transactional
    public PurchaseActionResult receive(PurchaseReceiveCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireRepairer(operator);
        return idempotencyService.execute(command.requestId(), ACTION_RECEIVE, PurchaseActionResult.class,
                () -> doReceive(command, operator));
    }

    private PurchaseActionResult doReceive(PurchaseReceiveCommand command, OperatorContext operator) {
        PurchaseOrder order = requirePurchaseOrder(command.purchaseNo());
        requireWorkshopScope(operator, order.getWorkshopId());
        requireVersion(order, command.businessVersion());
        if (PurchaseOrderStatus.ARRIVED != order.getStatus()) {
            throw new BusinessConflictException("仅已到货版本可确认领用");
        }
        if (!Objects.equals(order.getCurrentReceiverId(), operator.userId())) {
            throw new ForbiddenException("只有当前领用责任人可以确认领用");
        }
        RepairOrder repair = requireRepairOrder(order.getRepairNo());
        requireRepairActive(repair);

        String previousState = order.getStatus().name();
        String previousRepairState = repair.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        order.receive(operator.userId(), operator.snapshot(), now);
        order.touch(operator.userId(), now);
        PurchaseOrder saved = purchaseOrderRepository.save(order);

        List<RepairWaitRecord> openWaits = repairWaitRecordRepository
                .findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(repair.getRepairNo());
        List<RepairWaitRecord> ownWaits = receiptWaits(order, repair, openWaits);
        ownWaits.forEach(record -> record.end(now, operator.userId(), null));
        if (!ownWaits.isEmpty()) {
            repairWaitRecordRepository.saveAll(ownWaits);
        }

        List<RepairWaitRecord> remaining = repairWaitRecordRepository
                .findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(repair.getRepairNo());
        // 手工结束待料后工单可能已进入待确认或新一轮返工，补领物料不可回退状态。
        if (RepairOrderStatus.PURCHASING == repair.getStatus() && remaining.isEmpty()) {
            repair.transition(RepairOrderStatus.REPAIRING, null, now);
            repair.touch(operator.userId(), now);
            repairOrderRepository.save(repair);
        }

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.PURCHASE)
                .businessNo(order.getPurchaseNo())
                .action("RECEIVE")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(normalize(command.remark()))
                .detail(JsonUtil.writeAsString(receiveDetail(order, repair, ownWaits.size(), remaining.size())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        if (!ownWaits.isEmpty()) {
            auditService.record(AuditCommand.builder()
                    .businessType(AuditBusinessType.REPAIR)
                    .businessNo(repair.getRepairNo())
                    .action("WAIT_END")
                    .previousState(previousRepairState)
                    .nextState(repair.getStatus().name())
                    .targetRecord(order.getPurchaseNo())
                    .detail(JsonUtil.writeAsString(receiveDetail(order, repair, ownWaits.size(), remaining.size())))
                    .requestId(command.requestId())
                    .occurredAt(now)
                    .build());
        }

        notificationService.closeTodos(TodoType.PURCHASE_RECEIVE, order.getPurchaseNo(), TodoStatus.DONE);

        return PurchaseActionResult.of(saved, repair.getStatus().name(), event.getOperationNo(), now);
    }

    /**
     * 选出本次领用能结束的待料区间。驳回后重提仍在等同一批物料，保留各版本的开始时间。
     * 当前版本已手工恢复或不属于本轮时，补领不能结束其他待料。
     */
    private List<RepairWaitRecord> receiptWaits(PurchaseOrder order, RepairOrder repair,
                                                List<RepairWaitRecord> openWaits) {
        List<RepairWaitRecord> roundWaits = openWaits.stream()
                .filter(wait -> Objects.equals(order.getRepairNo(), wait.getRepairNo()))
                .filter(wait -> Objects.equals(repair.getCurrentRoundNo(), wait.getRoundNo()))
                .toList();
        if (roundWaits.stream().noneMatch(wait -> order.getPurchaseNo().equals(wait.getPurchaseNo()))) {
            return List.of();
        }
        var purchaseNos = new HashSet<String>();
        purchaseNos.add(order.getPurchaseNo());
        if (order.getVersion() > 1) {
            purchaseOrderRepository.findByGroupNoOrderByVersionAsc(order.getGroupNo()).stream()
                    .filter(version -> order.getRepairNo().equals(version.getRepairNo()))
                    .filter(version -> version.getVersion() < order.getVersion())
                    .filter(version -> version.getStatus() == PurchaseOrderStatus.REJECTED)
                    .map(PurchaseOrder::getPurchaseNo)
                    .forEach(purchaseNos::add);
        }
        return roundWaits.stream().filter(wait -> purchaseNos.contains(wait.getPurchaseNo())).toList();
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /**
     * 采购列表：先按角色与车间收敛范围，再叠加筛选，按申请提交时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<PurchaseOrderDTO> query(Request<PurchaseQueryCommand> request) {
        OperatorContext operator = currentOperatorService.current();
        Long workshopId = resolveReadWorkshop(operator);
        Long requesterId = resolveForcedRequester(operator);
        Sort sort = Sort.by(Sort.Order.desc("submittedAt"), Sort.Order.desc("id"));
        Page<PurchaseOrder> page = purchaseOrderRepository.findAll(
                purchaseOrderRepository.toSpecification(workshopId, requesterId, request.body()),
                PageRequest.of(request.page() - 1, request.size(), sort));
        Map<String, List<PurchaseItem>> itemMap = loadItems(
                page.getContent().stream().map(PurchaseOrder::getPurchaseNo).toList());
        return page.map(order -> PurchaseOrderDTO.of(order, itemMap.getOrDefault(order.getPurchaseNo(), List.of())));
    }

    /** 沿用采购列表的可见范围，禁止通过筛选下拉框获取无权查看的车间或人员信息。 */
    @Transactional(readOnly = true)
    public PurchasePeopleDTO queryPeople() {
        OperatorContext operator = currentOperatorService.current();
        Long workshopId = resolveReadWorkshop(operator);
        Long viewerId = resolveForcedRequester(operator);
        return new PurchasePeopleDTO(purchaseOrderRepository.findRequesters(workshopId, viewerId),
                purchaseOrderRepository.findApprovers(workshopId, viewerId));
    }

    /**
     * 采购详情：打开时按当前权限重新校验，返回物品明细、同组全部版本、附件与事件时间线。
     */
    @Transactional(readOnly = true)
    public PurchaseOrderDetailDTO detail(PurchaseDetailCommand command) {
        OperatorContext operator = currentOperatorService.current();
        PurchaseOrder order = requirePurchaseOrder(command.purchaseNo());
        requireReadScope(operator, order);

        List<PurchaseItem> items = purchaseItemRepository.findByPurchaseNoOrderBySeqAsc(order.getPurchaseNo());
        List<PurchaseOrder> versions = purchaseOrderRepository.findByGroupNoOrderByVersionAsc(order.getGroupNo());
        Map<String, List<PurchaseItem>> itemMap = loadItems(
                versions.stream().map(PurchaseOrder::getPurchaseNo).toList());

        List<Attachment> attachments = attachmentRepository
                .findByBizTypeAndBizNoOrderByUploadedAtAscIdAsc(AttachmentBizType.PURCHASE, order.getPurchaseNo());
        return new PurchaseOrderDetailDTO(
                PurchaseOrderDTO.of(order, items),
                items.stream().map(PurchaseItemDTO::of).toList(),
                versions.stream()
                        .map(version -> PurchaseOrderDTO.of(version,
                                itemMap.getOrDefault(version.getPurchaseNo(), List.of())))
                        .toList(),
                attachments.stream().map(AttachmentDTO::of).toList(),
                auditService.trace(AuditBusinessType.PURCHASE, order.getPurchaseNo()),
                managementActions(operator, order, versions, attachments)
        );
    }

    /** 详情沿用读取时已校验的车间范围。管理操作需另有业务角色，写入时仍由各动作独立校验。 */
    private List<String> managementActions(OperatorContext operator, PurchaseOrder order,
                                           List<PurchaseOrder> versions, List<Attachment> attachments) {
        if (operator.workshopId() == null || !operator.hasAny(BizRole.WORKSHOP_DIRECTOR, BizRole.REPAIR_SUPERVISOR)
                || versions.isEmpty() || !order.getPurchaseNo().equals(versions.get(versions.size() - 1).getPurchaseNo())) {
            return List.of();
        }
        // 缺失或已终结的关联维修单仅保留历史查询。
        boolean active = repairOrderRepository.findByRepairNo(order.getRepairNo())
                .map(RepairOrder::getStatus).filter(status -> !status.isTerminal()).isPresent();
        if (!active) {
            return List.of();
        }
        var codes = operator.permissionCodes();
        if (order.getStatus() == PurchaseOrderStatus.PENDING_APPROVAL && codes.contains(WorkOrderPermissions.APPROVE_PURCHASE)) {
            return List.of("APPROVE");
        }
        if (!operator.has(BizRole.REPAIR_SUPERVISOR)) {
            return List.of();
        }
        if (order.getStatus() == PurchaseOrderStatus.APPROVED && codes.contains(WorkOrderPermissions.PROCURE)) {
            return List.of("PROCURE");
        }
        if (order.getStatus() != PurchaseOrderStatus.PROCURING || !codes.contains(WorkOrderPermissions.ARRIVE_PURCHASE)) {
            return List.of();
        }
        List<String> actions = new ArrayList<>();
        if (codes.contains(WorkOrderPermissions.UPLOAD_ATTACHMENT)) {
            actions.add("UPLOAD_ARRIVED");
        }
        if (hasArrivalPhoto(order, attachments)) {
            actions.add("ARRIVE");
        }
        return actions;
    }

    /** 详情展示和实际登记使用相同凭证条件，旧版本或申请佐证不能作为到货凭证。 */
    private boolean hasArrivalPhoto(PurchaseOrder order, List<Attachment> attachments) {
        return attachments.stream().anyMatch(photo -> photo.getBizType() == AttachmentBizType.PURCHASE
                && photo.getStage() == AttachmentStage.ARRIVED
                && photo.getSyncStatus() == AttachmentSyncStatus.CONFIRMED
                && Objects.equals(order.getPurchaseNo(), photo.getBizNo())
                && Objects.equals(order.getVersion(), photo.getPurchaseVersion()));
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    private PurchaseOrder saveNewVersion(PurchaseOrder order) {
        try {
            return purchaseOrderRepository.saveAndFlush(order);
        } catch (DataIntegrityViolationException e) {
            log.warn("并发重提同一采购组版本被唯一约束拦截，groupNo={}, version={}",
                    order.getGroupNo(), order.getVersion());
            throw new BusinessConflictException("该采购组已存在相同版本，请刷新后重试");
        }
    }

    private List<PurchaseItem> buildItems(String purchaseNo, List<PurchaseItemCommand> commands) {
        if (null == commands || commands.isEmpty()) {
            throw new ServiceException("采购物品至少填写一行");
        }
        List<PurchaseItem> items = new ArrayList<>();
        for (int index = 0; index < commands.size(); index++) {
            PurchaseItemCommand item = commands.get(index);
            int row = index + 1;
            if (null == item) {
                throw new ServiceException(String.format("第 %d 行物品明细为空", row));
            }
            if (!item.validQuantity()) {
                throw new ServiceException(String.format("第 %d 行数量须为不超过 9 位的正整数", row));
            }
            items.add(PurchaseItem.of(purchaseNo, row,
                    requireText(item.name(), String.format("第 %d 行物品名称不能为空", row)),
                    requireText(item.specification(), String.format("第 %d 行规格型号不能为空", row)),
                    item.quantity(), item.unit(), item.purpose()));
        }
        return items;
    }

    private Map<String, List<PurchaseItem>> loadItems(List<String> purchaseNos) {
        if (purchaseNos.isEmpty()) {
            return Map.of();
        }
        return purchaseItemRepository.findByPurchaseNoInOrderByPurchaseNoAscSeqAsc(purchaseNos).stream()
                .collect(Collectors.groupingBy(PurchaseItem::getPurchaseNo));
    }

    private Map<String, Object> purchaseDetail(String groupNo,
                                               Integer version,
                                               String previousPurchaseNo,
                                               String repairNo,
                                               Integer roundNo,
                                               Integer itemCount) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("groupNo", groupNo);
        detail.put("version", version);
        detail.put("previousPurchaseNo", previousPurchaseNo);
        detail.put("repairNo", repairNo);
        detail.put("roundNo", roundNo);
        if (null != itemCount) {
            detail.put("itemCount", itemCount);
        }
        return detail;
    }

    private Map<String, Object> arrivalDetail(PurchaseOrder order, RepairOrder repair, int photoCount) {
        Map<String, Object> detail = purchaseDetail(order.getGroupNo(), order.getVersion(),
                order.getPreviousPurchaseNo(), order.getRepairNo(), repair.getCurrentRoundNo(), null);
        detail.put("arrivedPhotoCount", photoCount);
        return detail;
    }

    private Map<String, Object> receiveDetail(PurchaseOrder order,
                                              RepairOrder repair,
                                              int closedWaitCount,
                                              int remainingOpenWaitCount) {
        Map<String, Object> detail = purchaseDetail(order.getGroupNo(), order.getVersion(),
                order.getPreviousPurchaseNo(), order.getRepairNo(), repair.getCurrentRoundNo(), null);
        detail.put("closedWaitCount", closedWaitCount);
        detail.put("remainingOpenWaitCount", remainingOpenWaitCount);
        return detail;
    }

    private List<Long> approverIds(Long workshopId) {
        List<Long> approvers = new ArrayList<>(roleUserIds(workshopId, BizRole.WORKSHOP_DIRECTOR));
        approvers.addAll(roleUserIds(workshopId, BizRole.REPAIR_SUPERVISOR));
        return approvers;
    }

    private List<Long> roleUserIds(Long workshopId, BizRole role) {
        return userRepository.findEnabledByWorkshopAndRoleIds(workshopId, List.of(role.getRoleId()))
                .stream().map(UserInfo::getId).toList();
    }

    private PurchaseOrder requirePurchaseOrder(String purchaseNo) {
        return purchaseOrderRepository.findByPurchaseNo(requireText(purchaseNo, "采购单号不能为空"))
                .orElseThrow(() -> new ServiceException("采购单不存在"));
    }

    private RepairOrder requireRepairOrder(String repairNo) {
        return repairOrderRepository.findByRepairNo(requireText(repairNo, "维修单号不能为空"))
                .orElseThrow(() -> new ServiceException("维修单不存在"));
    }

    private RepairRound requireRound(String repairNo, Integer roundNo) {
        return repairRoundRepository.findByRepairNoAndRoundNo(repairNo, roundNo)
                .orElseThrow(() -> new ServiceException("维修轮次不存在"));
    }

    private void requireRepairActive(RepairOrder repair) {
        if (repair.getStatus().isTerminal()) {
            throw new BusinessConflictException("关联维修单已终结，采购处置规则见需求待确认项 Q-09");
        }
    }

    private void requireRepairer(OperatorContext operator) {
        if (!operator.has(BizRole.REPAIRER)) {
            throw new ForbiddenException("仅维修员可办理该动作");
        }
    }

    private void requireApprover(OperatorContext operator) {
        if (!operator.hasAny(BizRole.WORKSHOP_DIRECTOR, BizRole.REPAIR_SUPERVISOR)) {
            throw new ForbiddenException("仅本车间主任或维修主管可审批采购");
        }
        if (null == operator.workshopId()) {
            throw new ForbiddenException("当前账号未归属车间，无法办理业务");
        }
    }

    private void requireSupervisor(OperatorContext operator) {
        if (!operator.has(BizRole.REPAIR_SUPERVISOR)) {
            throw new ForbiddenException("仅本车间维修主管可办理该动作");
        }
        if (null == operator.workshopId()) {
            throw new ForbiddenException("当前账号未归属车间，无法办理业务");
        }
    }

    private void requireWorkshopScope(OperatorContext operator, Long workshopId) {
        if (operator.isAdmin()) {
            return;
        }
        if (null == operator.workshopId() || !operator.workshopId().equals(workshopId)) {
            throw new ForbiddenException("无权办理其他车间的采购单");
        }
    }

    private void requireReadScope(OperatorContext operator, PurchaseOrder order) {
        requireWorkshopScope(operator, order.getWorkshopId());
        if (operator.isAdmin() || operator.has(BizRole.WORKSHOP_DIRECTOR)
                || operator.has(BizRole.REPAIR_SUPERVISOR)) {
            return;
        }
        if (!Objects.equals(order.getRequesterId(), operator.userId())
                && !Objects.equals(order.getCurrentReceiverId(), operator.userId())) {
            throw new ForbiddenException("无权查看非本人经办的采购单");
        }
    }

    private Long resolveReadWorkshop(OperatorContext operator) {
        if (operator.isAdmin()) {
            return null;
        }
        if (null == operator.workshopId()) {
            throw new ForbiddenException("当前账号未归属车间，无法查询业务数据");
        }
        return operator.workshopId();
    }

    private Long resolveForcedRequester(OperatorContext operator) {
        if (operator.isAdmin() || operator.has(BizRole.WORKSHOP_DIRECTOR)
                || operator.has(BizRole.REPAIR_SUPERVISOR)) {
            return null;
        }
        return operator.userId();
    }

    private void requireVersion(PurchaseOrder order, Integer expected) {
        if (null == expected || !expected.equals(order.getBusinessVersion())) {
            throw new BusinessConflictException("单据已被他人更新，请刷新当前状态后重试");
        }
    }

    private void requireAssignee(RepairOrder repair, OperatorContext operator) {
        if (!Objects.equals(repair.getAssigneeId(), operator.userId())) {
            throw new ForbiddenException("只有被派维修员可以办理该动作");
        }
    }

    private void requireCurrentRound(RepairOrder repair, Integer roundNo) {
        if (!Objects.equals(repair.getCurrentRoundNo(), roundNo)) {
            throw new BusinessConflictException("维修轮次已变更，旧轮次请求无效，请刷新后重试");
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
