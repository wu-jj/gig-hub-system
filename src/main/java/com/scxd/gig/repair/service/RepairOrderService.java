package com.scxd.gig.repair.service;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.catalog.entity.FaultType;
import com.scxd.gig.catalog.repository.FaultTypeRepository;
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
import com.scxd.gig.organization.entity.FixtureAsset;
import com.scxd.gig.organization.entity.Machine;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.FixtureAssetRepository;
import com.scxd.gig.organization.repository.MachineRepository;
import com.scxd.gig.repair.access.RepairPurchaseGuard;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.command.RepairAcceptCommand;
import com.scxd.gig.repair.command.RepairConfirmCommand;
import com.scxd.gig.repair.command.RepairDetailCommand;
import com.scxd.gig.repair.command.RepairOrderCreateCommand;
import com.scxd.gig.repair.command.RepairRequestConfirmCommand;
import com.scxd.gig.repair.command.RepairResumeCommand;
import com.scxd.gig.repair.command.RepairVoidCommand;
import com.scxd.gig.repair.command.query.RepairQueryCommand;
import com.scxd.gig.repair.dto.RepairActionResult;
import com.scxd.gig.repair.dto.RepairOrderDTO;
import com.scxd.gig.repair.dto.RepairOrderDetailDTO;
import com.scxd.gig.repair.dto.RepairRoundDTO;
import com.scxd.gig.repair.dto.RepairTimingDTO;
import com.scxd.gig.repair.dto.RepairWaitRecordDTO;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.entity.RepairWaitRecord;
import com.scxd.gig.repair.enums.AssignType;
import com.scxd.gig.repair.enums.RepairConfirmResult;
import com.scxd.gig.repair.enums.RepairObjectType;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairRoundReasonType;
import com.scxd.gig.repair.enums.RepairUrgency;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.dto.UserAccountDTO;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 维修线服务。
 *
 * <p>状态流转、幂等、审计、通知与待办在同一事务内完成：动作回滚时一并回滚，
 * 不会出现「单据已变但流水缺失」或「业务未成但已通知」的中间态。</p>
 *
 * <p>接单、到岗、完工、请求确认与主任确认分别记录时间：不得用当前状态推断未采集的时间，
 * 也不得把完工照上传等同于主任确认成功。维修工时包含待料，待料时长单独列示。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RepairOrderService {

    private static final String ACTION_CREATE = "REPAIR_CREATE";

    private static final String ACTION_ACCEPT = "REPAIR_ACCEPT";

    private static final String ACTION_REQUEST_CONFIRM = "REPAIR_REQUEST_CONFIRM";

    private static final String ACTION_CONFIRM = "REPAIR_CONFIRM";

    private static final String ACTION_VOID = "REPAIR_VOID";

    private static final String ACTION_RESUME = "REPAIR_RESUME";

    private final RepairOrderRepository repairOrderRepository;

    private final RepairWorkflowAccess workflowAccess;

    private final RepairWorkflowQueryService workflowQuery;

    private final RepairLifecycleService lifecycle;

    private final RepairExceptionService problems;

    private final RepairRoundRepository repairRoundRepository;

    private final RepairWaitRecordRepository repairWaitRecordRepository;

    private final PurchaseOrderRepository purchaseOrderRepository;

    private final MachineRepository machineRepository;

    private final FixtureAssetRepository fixtureAssetRepository;

    private final FaultTypeRepository faultTypeRepository;

    private final UserRepository userRepository;

    private final AttachmentRepository attachmentRepository;

    private final SequenceService sequenceService;

    private final CurrentOperatorService currentOperatorService;

    private final IdempotencyService idempotencyService;

    private final AuditService auditService;

    private final NotificationService notificationService;

    /**
     * 采购联动守卫：作废前确认不存在未处置采购。采购模块未接入时不影响维修线自身流程。
     */
    private final ObjectProvider<RepairPurchaseGuard> repairPurchaseGuardProvider;

    // ------------------------------------------------------------------
    // 报修派工
    // ------------------------------------------------------------------

    /**
     * 发布报修派工：生成维修单号、固化故障信息与被派维修员，直接进入待接单。
     */
    @Transactional
    public RepairActionResult create(RepairOrderCreateCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireDirector(operator);
        return idempotencyService.executeReserved(command.requestId().trim(), ACTION_CREATE, operator, RepairActionResult.class,
                () -> doCreate(command, operator));
    }

    private RepairActionResult doCreate(RepairOrderCreateCommand command, OperatorContext operator) {
        RepairObjectType objectType = RepairObjectType.of(command.objectType());
        RepairTarget target = resolveTarget(command, objectType, operator.workshopId());
        String faultDescription = requireText(command.faultDescription(), "故障说明不能为空");
        String faultType = requireFaultType(command.faultType());
        RepairUrgency urgency = RepairUrgency.of(command.urgency());
        Assignee assignee = resolveAssignee(command.assignType(), command.assigneeId(), operator.workshopId());
        LocalDateTime now = TimeUtil.now();
        String repairNo = sequenceService.nextOrderNo();

        RepairOrder order = RepairOrder.dispatched(repairNo, target.factoryId(), operator.workshopId(),
                objectType, target.machineId(), target.machineCode(), target.machineName(),
                target.fixtureAssetId(), target.objectName(), target.objectCode(), target.station(),
                faultDescription, faultType, urgency, parseDateTime(command.expectedAt(), "期望修复时间"),
                normalize(command.remark()), assignee.assignType(), assignee.user().getId(),
                userSnapshot(assignee.user()), operator.userId(), operator.snapshot(), now);
        lifecycle.relate(order, command.relatedRepairNo(), true);
        // 派工批次按业务单号关联，主单带版本号，等批次就绪后仅持久化一次。
        lifecycle.dispatch(order, assignee.user(), command.scheduleId(), now);
        RepairOrder saved = repairOrderRepository.saveAndFlush(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR)
                .businessNo(repairNo)
                .action("CREATE")
                .targetRecord(order.getRelatedRepairNo())
                .nextState(saved.getStatus().name())
                .reason(faultDescription)
                .detail(JsonUtil.writeAsString(Map.of(
                        "objectType", objectType.name(),
                        "assignType", assignee.assignType().name(),
                        "assigneeId", assignee.user().getId(),
                        "candidateSnapshot", assignee.candidateSnapshot())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        ensureRound(repairNo, saved.getCurrentRoundNo(), RepairRoundReasonType.FIRST, null, null,
                event.getOperationNo());

        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(List.of(assignee.user().getId()))
                .type(MessageType.REPAIR_DISPATCH)
                .title(String.format("维修单 %s 待接单", repairNo))
                .summary(String.format("%s %s 故障：%s", objectType == RepairObjectType.EQUIPMENT ? "设备" : "检具",
                        target.objectName(), faultDescription))
                .bizType(AuditBusinessType.REPAIR)
                .bizNo(repairNo)
                .roundNo(saved.getCurrentRoundNo())
                .build());
        notificationService.openTodo(new TodoCommand(assignee.user().getId(), TodoType.REPAIR_ACCEPT,
                AuditBusinessType.REPAIR, repairNo));

        return RepairActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 接单
    // ------------------------------------------------------------------

    /**
     * 接单：只记录接受时间，到岗时间仍为空；返工轮由原维修员继续，无需重新接单。
     */
    @Transactional
    public RepairActionResult accept(RepairAcceptCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireRepairer(operator);
        return idempotencyService.executeReserved(command.requestId().trim(), ACTION_ACCEPT, operator, RepairActionResult.class,
                () -> doAccept(command, operator));
    }

    private RepairActionResult doAccept(RepairAcceptCommand command, OperatorContext operator) {
        RepairOrder order = lockOrder(command.repairNo());
        requireWorkshopScope(operator, order);
        requireVersion(order, command.businessVersion());
        if (RepairOrderStatus.WAIT_ACCEPT != order.getStatus()) {
            throw new BusinessConflictException("当前状态不允许接单");
        }
        requireAssignee(order, operator);

        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        lifecycle.accept(order, operator.userId(), now);
        order.touch(operator.userId(), now);
        RepairOrder saved = repairOrderRepository.saveAndFlush(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR)
                .businessNo(order.getRepairNo())
                .action("ACCEPT")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .detail(JsonUtil.writeAsString(Map.of("roundNo", saved.getCurrentRoundNo())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        return RepairActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 请求主任到场确认
    // ------------------------------------------------------------------

    /**
     * 请求主任到场确认：本轮到岗照与完工照齐全、待料已结束后才可发出；
     * 发出请求不等于主任确认成功。
     */
    @Transactional
    public RepairActionResult requestConfirm(RepairRequestConfirmCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireRepairer(operator);
        return idempotencyService.executeReserved(command.requestId().trim(), ACTION_REQUEST_CONFIRM, operator, RepairActionResult.class,
                () -> doRequestConfirm(command, operator));
    }

    private RepairActionResult doRequestConfirm(RepairRequestConfirmCommand command, OperatorContext operator) {
        RepairOrder order = lockOrder(command.repairNo());
        requireWorkshopScope(operator, order);
        requireVersion(order, command.businessVersion());
        if (RepairOrderStatus.REPAIRING != order.getStatus()) {
            throw new BusinessConflictException("当前状态不允许请求主任到场确认");
        }
        requireAssignee(order, operator);
        requireCurrentRound(order, command.roundNo());
        RepairRound round = requireRound(order.getRepairNo(), order.getCurrentRoundNo());
        if (!round.isArrived()) {
            throw new ServiceException("本轮缺少到岗照，不能请求主任到场确认");
        }
        if (!round.isFinished()) {
            throw new ServiceException("本轮缺少完工照，不能请求主任到场确认");
        }
        if (round.isConfirmRequested()) {
            throw new BusinessConflictException("本轮已发出确认请求，请等待主任结论");
        }
        requireNoOpenWait(order.getRepairNo());

        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        round.requestConfirm(now);
        repairRoundRepository.save(round);
        Long handlerId = lifecycle.requestConfirmation(order, operator.userId(), now);
        order.touch(operator.userId(), now);
        RepairOrder saved = repairOrderRepository.saveAndFlush(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR)
                .businessNo(order.getRepairNo())
                .action("REQUEST_CONFIRM")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(normalize(command.remark()))
                .detail(JsonUtil.writeAsString(Map.of("roundNo", round.getRoundNo())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        List<Long> directors = handlerId == null ? List.of() : List.of(handlerId);
        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(directors)
                .type(MessageType.REPAIR_CONFIRM_REQUEST)
                .title(String.format("维修单 %s 待到场确认", order.getRepairNo()))
                .summary(String.format("%s %s 第 %d 轮已完工，请现场核实",
                        order.getObjectName(), nullToEmpty(order.getMachineCode()), round.getRoundNo()))
                .bizType(AuditBusinessType.REPAIR)
                .bizNo(order.getRepairNo())
                .roundNo(round.getRoundNo())
                .build());
        directors.forEach(directorId -> notificationService.openTodo(new TodoCommand(directorId,
                TodoType.REPAIR_CONFIRM, AuditBusinessType.REPAIR, order.getRepairNo())));

        return RepairActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 主任确认
    // ------------------------------------------------------------------

    /**
     * 主任确认：成功结单并写确认时间；返工必须填写原因，保留本轮并追加新轮给原维修员。
     * 同轮只产生一次有效结论，两位有权主任竞争时只接受首个有效结论。
     */
    @Transactional
    public RepairActionResult confirm(RepairConfirmCommand command) {
        OperatorContext operator = currentOperatorService.current();
        return idempotencyService.executeReserved(command.requestId().trim(), ACTION_CONFIRM, operator, RepairActionResult.class,
                () -> doConfirm(command, operator));
    }

    private RepairActionResult doConfirm(RepairConfirmCommand command, OperatorContext operator) {
        RepairOrder order = lockOrder(command.repairNo());
        workflowAccess.requireManager(operator, order, 100204L);
        requireVersion(order, command.businessVersion());
        if (RepairOrderStatus.WAIT_CONFIRM != order.getStatus()) {
            throw new BusinessConflictException("当前状态不允许提交确认结论");
        }
        requireCurrentRound(order, command.roundNo());
        RepairRound round = requireRound(order.getRepairNo(), order.getCurrentRoundNo());
        if (round.isConfirmed()) {
            throw new BusinessConflictException("本轮已产生有效结论");
        }

        RepairConfirmResult result = RepairConfirmResult.of(command.result());
        String reason = RepairConfirmResult.REWORK == result
                ? requireText(command.reason(), "返工必须填写原因")
                : normalize(command.reason());
        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();

        round.confirm(result, operator.userId(), operator.snapshot(), now, reason);
        repairRoundRepository.save(round);
        RepairException handover = lifecycle.confirm(order, result == RepairConfirmResult.SUCCESS, operator.userId(), now);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR)
                .businessNo(order.getRepairNo())
                .action("CONFIRM")
                .nextState(order.getStatus().name())
                .previousState(previousState)
                .reason(reason)
                .detail(JsonUtil.writeAsString(Map.of(
                        "roundNo", round.getRoundNo(),
                        "result", result.name())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        RepairOrder saved;
        if (RepairConfirmResult.SUCCESS == result) {
            order.touch(operator.userId(), now);
            saved = repairOrderRepository.saveAndFlush(order);
            notificationService.closeTodos(TodoType.REPAIR_CONFIRM, order.getRepairNo(), TodoStatus.DONE);
            notifyConfirmResult(event.getOperationNo(), saved, round.getRoundNo(), result, reason);
            return RepairActionResult.of(saved, event.getOperationNo(), now);
        }

        int nextRoundNo = order.getCurrentRoundNo();
        order.touch(operator.userId(), now);
        saved = repairOrderRepository.saveAndFlush(order);
        ensureRound(order.getRepairNo(), nextRoundNo, RepairRoundReasonType.REWORK, null, round.getRoundNo(),
                event.getOperationNo());
        notificationService.closeTodos(TodoType.REPAIR_CONFIRM, order.getRepairNo(), TodoStatus.DONE);
        if (handover == null) {
            notifyConfirmResult(event.getOperationNo(), saved, nextRoundNo, result, reason);
        } else {
            problems.notifyHandler(handover, saved, event.getOperationNo());
        }

        return RepairActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 作废
    // ------------------------------------------------------------------

    /**
     * 作废：仅非终态可作废，原因必填，原记录与采购全部保留。
     * 仍存在未处置采购时拒绝作废，由甲方先完成授权处置，处置规则见需求待确认项 Q-09。
     */
    @Transactional
    public RepairActionResult voidOrder(RepairVoidCommand command) {
        OperatorContext operator = currentOperatorService.current();
        return idempotencyService.executeReserved(command.requestId().trim(), ACTION_VOID, operator, RepairActionResult.class,
                () -> doVoid(command, operator));
    }

    private RepairActionResult doVoid(RepairVoidCommand command, OperatorContext operator) {
        RepairOrder order = lockOrder(command.repairNo());
        workflowAccess.requireManager(operator, order, 100205L);
        requireVersion(order, command.businessVersion());
        if (order.getStatus().isTerminal()) {
            throw new BusinessConflictException("终态单据不能作废");
        }
        repairPurchaseGuardProvider.ifAvailable(guard -> guard.requireNoOpenPurchase(order.getRepairNo()));
        String reason = requireText(command.reason(), "作废原因不能为空");
        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();

        lifecycle.relate(order, command.relatedRepairNo(), false);
        lifecycle.voidOrder(order, reason, operator.userId(), now);
        order.touch(operator.userId(), now);
        RepairOrder saved = repairOrderRepository.saveAndFlush(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR)
                .businessNo(order.getRepairNo())
                .action("VOID")
                .targetRecord(order.getRelatedRepairNo())
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(reason)
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        notificationService.closeTodos(TodoType.REPAIR_ACCEPT, order.getRepairNo(), TodoStatus.INVALID);
        notificationService.closeTodos(TodoType.REPAIR_CONFIRM, order.getRepairNo(), TodoStatus.INVALID);
        List<Long> recipients = new ArrayList<>(roleUserIds(order.getWorkshopId(), BizRole.WORKSHOP_DIRECTOR));
        recipients.add(saved.getAssigneeId());
        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(recipients)
                .type(MessageType.VOID_OR_CORRECTION)
                .title(String.format("维修单 %s 已作废", order.getRepairNo()))
                .summary(reason)
                .bizType(AuditBusinessType.REPAIR)
                .bizNo(order.getRepairNo())
                .roundNo(saved.getCurrentRoundNo())
                .build());

        return RepairActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 待料恢复维修
    // ------------------------------------------------------------------

    /**
     * 待料恢复维修：仍有未领物料时必须说明原因；恢复后追加待料结束事件，维修工时不扣减待料。
     */
    @Transactional
    public RepairActionResult resume(RepairResumeCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireRepairer(operator);
        return idempotencyService.executeReserved(command.requestId().trim(), ACTION_RESUME, operator, RepairActionResult.class,
                () -> doResume(command, operator));
    }

    private RepairActionResult doResume(RepairResumeCommand command, OperatorContext operator) {
        RepairOrder order = lockOrder(command.repairNo());
        requireWorkshopScope(operator, order);
        requireVersion(order, command.businessVersion());
        if (RepairOrderStatus.PURCHASING != order.getStatus()) {
            throw new BusinessConflictException("仅采购中状态可恢复维修");
        }
        requireAssignee(order, operator);
        requireCurrentRound(order, command.roundNo());
        List<RepairWaitRecord> openWaits = repairWaitRecordRepository
                .findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(order.getRepairNo());
        if (openWaits.isEmpty()) {
            throw new BusinessConflictException("当前没有未结束的待料区间，无需恢复维修");
        }
        String reason = requireText(command.reason(), "恢复原因不能为空");
        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();

        openWaits.forEach(record -> record.end(now, operator.userId(), reason));
        repairWaitRecordRepository.saveAll(openWaits);
        order.transition(RepairOrderStatus.REPAIRING, null, now);
        order.touch(operator.userId(), now);
        RepairOrder saved = repairOrderRepository.saveAndFlush(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR)
                .businessNo(order.getRepairNo())
                .action("RESUME")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(reason)
                .detail(JsonUtil.writeAsString(Map.of(
                        "roundNo", saved.getCurrentRoundNo(),
                        "closedWaitCount", openWaits.size())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        return RepairActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /**
     * 维修单列表：先按角色与车间收敛范围，再叠加筛选条件，按报修派工时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<RepairOrderDTO> query(Request<RepairQueryCommand> request) {
        OperatorContext operator = currentOperatorService.current();
        Sort sort = Sort.by(Sort.Order.desc("dispatchedAt"), Sort.Order.desc("id"));
        return repairOrderRepository
                .findAll(repairOrderRepository.toSpecification(null, null, request.body(), operator.userId())
                                .and(workflowAccess.readable(operator)),
                        PageRequest.of(request.page() - 1, request.size(), sort))
                .map(RepairOrderDTO::of);
    }

    /**
     * 维修单详情：打开时按当前权限重新校验，返回历轮记录、待料区间、附件、事件与单据计时。
     */
    @Transactional(readOnly = true)
    public RepairOrderDetailDTO detail(RepairDetailCommand command) {
        OperatorContext operator = currentOperatorService.current();
        String no = requireText(command.repairNo(), "维修单号不能为空");
        RepairOrder order = repairOrderRepository.findOne(workflowAccess.readable(operator)
                        .and((root, query, builder) -> builder.equal(root.get("repairNo"), no)))
                .orElseThrow(() -> new ForbiddenException("工单不存在或无权查看"));

        LocalDateTime now = TimeUtil.now();
        List<RepairRound> rounds = repairRoundRepository.findByRepairNoOrderByRoundNoAsc(order.getRepairNo());
        List<RepairWaitRecord> waitRecords = repairWaitRecordRepository
                .findByRepairNoOrderByStartedAtAscIdAsc(order.getRepairNo());

        boolean ready = waitRecords.stream().noneMatch(wait -> wait.getEndedAt() == null)
                && rounds.stream().anyMatch(round -> Objects.equals(order.getCurrentRoundNo(), round.getRoundNo())
                && round.isArrived() && round.isFinished() && !round.isConfirmRequested());
        RepairWorkflowQueryService.WorkflowView view = workflowQuery.detailView(order, operator, ready);
        return new RepairOrderDetailDTO(
                RepairOrderDTO.of(order),
                rounds.stream().map(round -> RepairRoundDTO.of(round, now)).toList(),
                waitRecords.stream().map(record -> RepairWaitRecordDTO.of(record, now)).toList(),
                attachmentRepository.findByBizTypeAndBizNoOrderByUploadedAtAscIdAsc(AttachmentBizType.REPAIR,
                                order.getRepairNo())
                        .stream().map(AttachmentDTO::of).toList(),
                auditService.trace(order.getRepairNo()),
                timing(order, rounds, waitRecords, now),
                purchaseGroups(operator, order),
                view.assignments(), view.exceptions(), view.actions(), view.handlerName()
        );
    }

    /**
     * 派工候选：只返回本车间启用中的维修员，停用账号不进入候选集。
     */
    @Transactional(readOnly = true)
    public List<UserAccountDTO> candidates() {
        OperatorContext operator = currentOperatorService.current();
        requireDirector(operator);
        return userRepository
                .findEnabledByWorkshopAndRoleIds(operator.workshopId(), List.of(BizRole.REPAIRER.getRoleId()))
                .stream().filter(RepairWorkflowAccess::eligibleRepairer).map(UserAccountDTO::of).toList();
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    private void notifyConfirmResult(String eventNo,
                                     RepairOrder order,
                                     Integer roundNo,
                                     RepairConfirmResult result,
                                     String reason) {
        notificationService.notify(NotifyCommand.builder()
                .eventNo(eventNo)
                .recipientIds(List.of(order.getAssigneeId()))
                .type(MessageType.REPAIR_CONFIRM_RESULT)
                .title(RepairConfirmResult.SUCCESS == result
                        ? String.format("维修单 %s 确认成功", order.getRepairNo())
                        : String.format("维修单 %s 退回返工", order.getRepairNo()))
                .summary(RepairConfirmResult.SUCCESS == result
                        ? String.format("%s 已确认正常运行", order.getObjectName())
                        : String.format("第 %d 轮需返工，原因：%s", roundNo, reason))
                .bizType(AuditBusinessType.REPAIR)
                .bizNo(order.getRepairNo())
                .roundNo(roundNo)
                .build());
    }

    private List<RepairOrderDetailDTO.PurchaseGroup> purchaseGroups(OperatorContext operator, RepairOrder order) {
        if (!operator.hasPermissions(java.util.Set.of(100306L))) {
            return List.of();
        }
        Long requesterId = operator.isAdmin() || operator.hasAny(BizRole.WORKSHOP_DIRECTOR, BizRole.REPAIR_SUPERVISOR)
                ? null : operator.userId();
        return purchaseOrderRepository.findLatestForRepair(order.getRepairNo(), order.getWorkshopId(), requesterId)
                .stream()
                .map(purchase -> new RepairOrderDetailDTO.PurchaseGroup(
                        purchase.getGroupNo(), purchase.getPurchaseNo(), purchase.getVersion(), purchase.getStatus()))
                .toList();
    }

    private RepairTimingDTO timing(RepairOrder order,
                                   List<RepairRound> rounds,
                                   List<RepairWaitRecord> waitRecords,
                                   LocalDateTime now) {
        Long responseMinutes = null;
        Long repairMinutes = null;
        Long currentRoundElapsedMinutes = null;
        long finishedMinutes = 0L;
        boolean hasFinished = false;
        for (RepairRound round : rounds) {
            if (null == round.getStartedAt()) {
                continue;
            }
            if (null != round.getFinishedAt()) {
                finishedMinutes += Duration.between(round.getStartedAt(), round.getFinishedAt()).toMinutes();
                hasFinished = true;
            } else {
                currentRoundElapsedMinutes = Duration.between(round.getStartedAt(), now).toMinutes();
            }
            if (null == responseMinutes && null != order.getAcceptedAt() && 1 == round.getRoundNo()) {
                responseMinutes = Duration.between(order.getAcceptedAt(), round.getStartedAt()).toMinutes();
            }
        }
        if (hasFinished) {
            repairMinutes = finishedMinutes;
        }

        List<Interval> closedWaits = new ArrayList<>();
        List<Interval> openWaits = new ArrayList<>();
        waitRecords.forEach(record -> {
            if (null == record.getEndedAt()) {
                openWaits.add(new Interval(record.getStartedAt(), now));
            } else {
                closedWaits.add(new Interval(record.getStartedAt(), record.getEndedAt()));
            }
        });

        Long cycleMinutes = null;
        if (RepairOrderStatus.SUCCESS == order.getStatus() && null != order.getDoneAt()) {
            cycleMinutes = Duration.between(order.getDispatchedAt(), order.getDoneAt()).toMinutes();
        }
        Long downtimeMinutes = null;
        if (null != order.getDowntimeStart() && null != order.getDowntimeEnd()) {
            downtimeMinutes = Duration.between(order.getDowntimeStart(), order.getDowntimeEnd()).toMinutes();
        }

        return new RepairTimingDTO(
                responseMinutes,
                repairMinutes,
                currentRoundElapsedMinutes,
                closedWaits.isEmpty() ? null : unionMinutes(closedWaits),
                openWaits.isEmpty() ? null : unionMinutes(openWaits),
                !openWaits.isEmpty(),
                cycleMinutes,
                downtimeMinutes
        );
    }

    /**
     * 多段区间取并集，重叠只算一次。
     */
    private long unionMinutes(List<Interval> intervals) {
        List<Interval> sorted = intervals.stream()
                .sorted(Comparator.comparing(Interval::start))
                .toList();
        long total = 0L;
        LocalDateTime currentStart = sorted.get(0).start();
        LocalDateTime currentEnd = sorted.get(0).end();
        for (int index = 1; index < sorted.size(); index++) {
            Interval interval = sorted.get(index);
            if (!interval.start().isAfter(currentEnd)) {
                if (interval.end().isAfter(currentEnd)) {
                    currentEnd = interval.end();
                }
                continue;
            }
            total += Duration.between(currentStart, currentEnd).toMinutes();
            currentStart = interval.start();
            currentEnd = interval.end();
        }
        total += Duration.between(currentStart, currentEnd).toMinutes();
        return total;
    }

    private void requireNoOpenWait(String repairNo) {
        if (!repairWaitRecordRepository.findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(repairNo).isEmpty()) {
            throw new BusinessConflictException("存在未结束的待料区间，需先领用或说明原因恢复维修");
        }
    }

    private RepairRound ensureRound(String repairNo,
                                    Integer roundNo,
                                    RepairRoundReasonType reasonType,
                                    String correctionReason,
                                    Integer relatedRoundNo,
                                    String operationNo) {
        return repairRoundRepository.findByRepairNoAndRoundNo(repairNo, roundNo)
                .orElseGet(() -> repairRoundRepository.save(RepairRound.of(repairNo, roundNo, reasonType,
                        correctionReason, relatedRoundNo, operationNo)));
    }

    private RepairTarget resolveTarget(RepairOrderCreateCommand command, RepairObjectType objectType, Long workshopId) {
        if (RepairObjectType.EQUIPMENT == objectType) {
            if (null == command.machineId()) {
                throw new ServiceException("设备报修必须选择本车间机台");
            }
            Machine machine = requireMachine(command.machineId(), workshopId);
            String objectName = StringUtils.hasText(machine.getName()) ? machine.getName() : machine.getCode();
            return new RepairTarget(machine.getFactoryId(), machine.getId(), machine.getCode(), machine.getName(),
                    null, objectName, machine.getCode(), normalize(command.station()));
        }
        if (null == command.fixtureAssetId()) {
            throw new ServiceException("检具报修必须选择本车间检具");
        }
        FixtureAsset fixture = requireFixture(command.fixtureAssetId(), workshopId);
        String objectName = StringUtils.hasText(command.objectName()) ? command.objectName().trim() : fixture.getName();
        String objectCode = StringUtils.hasText(command.objectCode()) ? command.objectCode().trim() : fixture.getCode();
        String station = StringUtils.hasText(command.station()) ? command.station().trim() : fixture.getStation();
        if (!StringUtils.hasText(station)) {
            throw new ServiceException("检具报修必须填写所在工位，作为照片水印内容");
        }
        return new RepairTarget(fixture.getFactoryId(), null, station, null, fixture.getId(), objectName,
                objectCode, station);
    }

    private Machine requireMachine(Long machineId, Long workshopId) {
        Machine machine = machineRepository.findById(machineId)
                .orElseThrow(() -> new ServiceException("机台不存在"));
        if (!machine.getWorkshopId().equals(workshopId)) {
            throw new ForbiddenException("不能选择其他车间的机台");
        }
        if (AssetStatus.ENABLED != machine.getStatus()) {
            throw new ServiceException("机台已停用，不能用于报修");
        }
        return machine;
    }

    private FixtureAsset requireFixture(Long fixtureAssetId, Long workshopId) {
        FixtureAsset fixture = fixtureAssetRepository.findById(fixtureAssetId)
                .orElseThrow(() -> new ServiceException("检具不存在"));
        if (!fixture.getWorkshopId().equals(workshopId)) {
            throw new ForbiddenException("不能选择其他车间的检具");
        }
        if (AssetStatus.ENABLED != fixture.getStatus()) {
            throw new ServiceException("检具已停用，不能用于报修");
        }
        return fixture;
    }

    private String requireFaultType(String faultType) {
        if (!StringUtils.hasText(faultType)) {
            return null;
        }
        FaultType type = faultTypeRepository.findByCode(faultType.trim())
                .orElseThrow(() -> new ServiceException("故障分类不存在"));
        if (AssetStatus.ENABLED != type.getStatus()) {
            throw new ServiceException("故障分类已停用，不能用于报修");
        }
        return type.getCode();
    }

    private Assignee resolveAssignee(String assignType, Long assigneeId, Long workshopId) {
        AssignType type = AssignType.of(assignType);
        List<UserInfo> candidates = userRepository.findEnabledByWorkshopAndRoleIds(workshopId,
                List.of(BizRole.REPAIRER.getRoleId())).stream().filter(RepairWorkflowAccess::eligibleRepairer).toList();
        if (candidates.isEmpty()) {
            throw new ServiceException("本车间没有可派的启用维修员");
        }
        UserInfo assignee;
        if (AssignType.DESIGNATED == type) {
            if (null == assigneeId) {
                throw new ServiceException("指定派工必须选择被派维修员");
            }
            assignee = candidates.stream()
                    .filter(candidate -> candidate.getId().equals(assigneeId))
                    .findFirst()
                    .orElseThrow(() -> new ServiceException("指定人员不在本车间合法候选范围内"));
        } else {
            assignee = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        }
        return new Assignee(type, assignee, candidateSnapshot(candidates));
    }

    private String candidateSnapshot(List<UserInfo> candidates) {
        String snapshot = candidates.stream()
                .map(user -> user.getId() + "|" + nullToEmpty(user.getEmployeeNo()) + "|" + user.displayLabel())
                .collect(Collectors.joining(";"));
        return snapshot.length() > 2000 ? snapshot.substring(0, 2000) : snapshot;
    }

    private String userSnapshot(UserInfo user) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("userId", user.getId());
        snapshot.put("name", user.displayLabel());
        snapshot.put("employeeNo", user.getEmployeeNo());
        snapshot.put("factoryId", user.getFactoryId());
        snapshot.put("workshopId", user.getWorkshopId());
        if (null != user.getRoles()) {
            snapshot.put("roles", user.getRoles().stream()
                    .map(role -> role.getRoleName())
                    .sorted()
                    .toList());
        }
        return JsonUtil.writeAsString(snapshot);
    }

    private List<Long> roleUserIds(Long workshopId, BizRole role) {
        return userRepository.findEnabledByWorkshopAndRoleIds(workshopId, List.of(role.getRoleId()))
                .stream().map(UserInfo::getId).toList();
    }

    private RepairOrder lockOrder(String repairNo) {
        return repairOrderRepository.lockByRepairNo(requireText(repairNo, "维修单号不能为空"))
                .orElseThrow(() -> new ServiceException("维修单不存在"));
    }

    private RepairRound requireRound(String repairNo, Integer roundNo) {
        return repairRoundRepository.findByRepairNoAndRoundNo(repairNo, roundNo)
                .orElseThrow(() -> new ServiceException("维修轮次不存在"));
    }

    private void requireDirector(OperatorContext operator) {
        if (operator.isAdmin() || !operator.has(BizRole.WORKSHOP_DIRECTOR)) {
            throw new ForbiddenException("仅本车间主任可办理该动作");
        }
        if (null == operator.workshopId()) {
            throw new ForbiddenException("当前账号未归属车间，无法办理业务");
        }
    }

    private void requireRepairer(OperatorContext operator) {
        if (operator.isAdmin() || !operator.has(BizRole.REPAIRER)) {
            throw new ForbiddenException("仅维修员可办理该动作");
        }
    }

    private void requireWorkshopScope(OperatorContext operator, RepairOrder order) {
        if (operator.isAdmin()) {
            return;
        }
        if (null == operator.workshopId() || !operator.workshopId().equals(order.getWorkshopId())) {
            throw new ForbiddenException("无权办理其他车间的维修单");
        }
    }

    private void requireVersion(RepairOrder order, Integer expected) {
        if (null == expected || !expected.equals(order.getBusinessVersion())) {
            throw new BusinessConflictException("单据已被他人更新，请刷新当前状态后重试");
        }
    }

    private void requireAssignee(RepairOrder order, OperatorContext operator) {
        if (!Objects.equals(order.getAssigneeId(), operator.userId())) {
            throw new ForbiddenException("只有被派维修员可以办理该动作");
        }
    }

    private void requireCurrentRound(RepairOrder order, Integer roundNo) {
        if (!Objects.equals(order.getCurrentRoundNo(), roundNo)) {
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

    private String nullToEmpty(String value) {
        return null == value ? "" : value;
    }

    private LocalDateTime parseDateTime(String value, String fieldName) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String text = value.trim();
        try {
            return LocalDateTime.parse(text);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(text).atZoneSameInstant(TimeUtil.ZONE).toLocalDateTime();
            } catch (DateTimeParseException offsetFailed) {
                try {
                    return LocalDate.parse(text).atStartOfDay();
                } catch (DateTimeParseException dateFailed) {
                    throw new ServiceException(String.format("%s格式不正确，请使用 ISO-8601 时间格式", fieldName));
                }
            }
        }
    }

    /**
     * 报修对象解析结果：设备取机台快照，检具取台账与工位。
     */
    private record RepairTarget(Long factoryId,
                                Long machineId,
                                String machineCode,
                                String machineName,
                                Long fixtureAssetId,
                                String objectName,
                                String objectCode,
                                String station) {
    }

    /**
     * 派工结果：分配方式、实际被派人以及本次使用的合法候选集依据。
     */
    private record Assignee(AssignType assignType, UserInfo user, String candidateSnapshot) {
    }

    /**
     * 计时区间：多段区间取并集时使用。
     */
    private record Interval(LocalDateTime start, LocalDateTime end) {
    }
}
