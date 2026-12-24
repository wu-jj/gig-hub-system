package com.scxd.gig.debug.service;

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
import com.scxd.gig.catalog.entity.ProcessInfo;
import com.scxd.gig.catalog.entity.Product;
import com.scxd.gig.catalog.repository.ProcessInfoRepository;
import com.scxd.gig.catalog.repository.ProductProcessRepository;
import com.scxd.gig.catalog.repository.ProductRepository;
import com.scxd.gig.debug.command.DebugAcceptCommand;
import com.scxd.gig.debug.command.DebugClaimCommand;
import com.scxd.gig.debug.command.DebugCorrectionCommand;
import com.scxd.gig.debug.command.DebugDefectCommand;
import com.scxd.gig.debug.command.DebugDetailCommand;
import com.scxd.gig.debug.command.DebugFeedbackCommand;
import com.scxd.gig.debug.command.DebugInspectCommand;
import com.scxd.gig.debug.command.DebugOrderCreateCommand;
import com.scxd.gig.debug.command.DebugPublishCommand;
import com.scxd.gig.debug.command.DebugReadyOrderCommand;
import com.scxd.gig.debug.command.DebugReissueCommand;
import com.scxd.gig.debug.command.DebugSubmitCommand;
import com.scxd.gig.debug.command.DebugVoidCommand;
import com.scxd.gig.debug.command.query.DebugQueryCommand;
import com.scxd.gig.debug.command.query.InspectionPoolCommand;
import com.scxd.gig.debug.dto.DebugActionResult;
import com.scxd.gig.debug.dto.DebugDefectDTO;
import com.scxd.gig.debug.dto.DebugDispatchDTO;
import com.scxd.gig.debug.dto.DebugFeedbackDTO;
import com.scxd.gig.debug.dto.DebugOrderDTO;
import com.scxd.gig.debug.dto.DebugOrderDetailDTO;
import com.scxd.gig.debug.dto.DebugRoundDTO;
import com.scxd.gig.debug.dto.InspectionPoolDTO;
import com.scxd.gig.debug.entity.DebugDefect;
import com.scxd.gig.debug.entity.DebugDispatch;
import com.scxd.gig.debug.entity.DebugFeedback;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugPrepRecord;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.AssignType;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.debug.enums.InspectionResult;
import com.scxd.gig.debug.enums.PreparationStatus;
import com.scxd.gig.debug.enums.RoundReasonType;
import com.scxd.gig.debug.repository.DebugDefectRepository;
import com.scxd.gig.debug.repository.DebugDispatchRepository;
import com.scxd.gig.debug.repository.DebugFeedbackRepository;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.debug.repository.DebugPrepRecordRepository;
import com.scxd.gig.debug.repository.DebugRoundRepository;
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
import com.scxd.gig.organization.entity.Machine;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.MachineRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.dto.UserAccountDTO;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.ClientType;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.security.authorization.WorkOrderPermissions;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 调试线服务。
 *
 * <p>状态流转、幂等、审计、通知与待办在同一事务内完成：动作回滚时一并回滚，
 * 不会出现「单据已变但流水缺失」或「业务未成但已通知」的中间态。</p>
 *
 * <p>准备不足不增加检验返工次数；重派不增加工单数、不覆盖首次派单时间；
 * 返工与纠错才增加轮次，历轮结论与照片全部保留。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DebugOrderService {

    private static final String ACTION_CREATE = "DEBUG_CREATE";

    private static final String ACTION_REBUILD = "DEBUG_REBUILD";

    private static final String REBUILD_EVENT = "REBUILD";

    private static final String ACTION_PUBLISH = "DEBUG_PUBLISH";

    private static final String ACTION_CREATE_AND_PUBLISH = "DEBUG_CREATE_AND_PUBLISH";

    private static final String ACTION_REISSUE = "DEBUG_REISSUE";

    private static final String ACTION_ACCEPT = "DEBUG_ACCEPT";

    private static final String ACTION_FEEDBACK = "DEBUG_FEEDBACK";

    private static final String ACTION_SUBMIT = "DEBUG_SUBMIT";

    private static final String ACTION_CLAIM = "DEBUG_CLAIM";

    private static final String ACTION_INSPECT = "DEBUG_INSPECT";

    private static final String ACTION_VOID = "DEBUG_VOID";

    private static final String ACTION_CORRECTION = "DEBUG_CORRECTION";

    private static final String CORRECTION_EXECUTE = "EXECUTE";

    private static final String CORRECTION_INSPECT = "INSPECT";

    private static final Set<DebugOrderStatus> FEEDBACK_ALLOWED = Set.of(
            DebugOrderStatus.WAIT_ACCEPT, DebugOrderStatus.DEBUGGING, DebugOrderStatus.REWORKING);

    private final DebugOrderRepository debugOrderRepository;

    private final DebugPrepRecordRepository debugPrepRecordRepository;

    private final DebugDispatchRepository debugDispatchRepository;

    private final DebugFeedbackRepository debugFeedbackRepository;

    private final DebugRoundRepository debugRoundRepository;

    private final DebugDefectRepository debugDefectRepository;

    private final MachineRepository machineRepository;

    private final ProductRepository productRepository;

    private final ProcessInfoRepository processInfoRepository;

    private final ProductProcessRepository productProcessRepository;

    private final UserRepository userRepository;

    private final AttachmentRepository attachmentRepository;

    private final SequenceService sequenceService;

    private final CurrentOperatorService currentOperatorService;

    private final IdempotencyService idempotencyService;

    private final AuditService auditService;

    private final NotificationService notificationService;

    // ------------------------------------------------------------------
    // 保存待准备
    // ------------------------------------------------------------------

    /**
     * 保存待准备：生成单号并固化任务内容，进入主任准备待办，尚不通知调试员。
     */
    @Transactional
    public DebugActionResult create(DebugOrderCreateCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireDirector(operator);
        if (command.sourceOrderNo() != null || command.sourceBusinessVersion() != null) {
            return rebuild(command, operator);
        }
        return idempotencyService.execute(command.requestId(), ACTION_CREATE, DebugActionResult.class,
                () -> doCreate(command, operator, null));
    }

    /** 原单保持只读。同一请求直接回放首次结果，其他请求必须在原单锁内核对重建流水。 */
    private DebugActionResult rebuild(DebugOrderCreateCommand command, OperatorContext operator) {
        // 超级管理员只读历史业务，即使账号兼任主任也不能从作废单重建。
        if (operator.isAdmin() || !operator.permissionCodes().contains(WorkOrderPermissions.CREATE_DEBUG)) {
            throw new ForbiddenException("关联重建仅限有建单权限的本车间主任，超级管理员只读");
        }
        if (!StringUtils.hasText(command.sourceOrderNo()) || command.sourceBusinessVersion() == null) {
            throw new ServiceException("关联重建必须同时提供原调试单号和业务版本");
        }
        String requestId = requireText(command.requestId(), "请求标识不能为空");
        DebugOrder source = debugOrderRepository.findByOrderNoAndWorkshopId(
                        command.sourceOrderNo().trim(), operator.workshopId())
                .orElseThrow(() -> new ForbiddenException("原调试单不存在或不属于本车间"));
        requireVersion(source, command.sourceBusinessVersion());
        if (source.getStatus() != DebugOrderStatus.VOIDED) {
            throw new BusinessConflictException("仅已作废的调试单可以关联重建");
        }
        requireText(source.getVoidReason(), "原调试单缺少作废原因，不能关联重建");
        String key = scopedRequestKey(operator, source.getOrderNo() + ":" + requestId);
        return idempotencyService.executeReserved(key, ACTION_REBUILD, operator, DebugActionResult.class, () -> {
            if (auditService.hasActionForUpdate(AuditBusinessType.DEBUG, source.getOrderNo(), REBUILD_EVENT)) {
                throw new BusinessConflictException("该调试单已关联重建，请刷新原单查看新单号");
            }
            return doCreate(command, operator, source);
        });
    }

    private DebugActionResult doCreate(DebugOrderCreateCommand command, OperatorContext operator, DebugOrder source) {
        Machine machine = requireMachine(command.machineId(), operator.workshopId());
        Product product = requireProduct(command.productId());
        ProcessInfo process = requireProcess(command.processId());
        if (source != null) {
            requireProductProcess(product, process);
        }
        if (command.preparedItems() != null && command.preparationItems() != null) {
            throw new ServiceException("已准备项目与准备缺项不能同时提交");
        }
        // 新建和关联重建共享暂存语义。旧 App 传的是缺项，不能按新版勾选结果入账。
        DebugPreparation.Progress progress = command.preparedItems() == null ? null
                : new DebugPreparation.Progress(command.preparedItems().stream().filter(StringUtils::hasText)
                        .map(String::strip).distinct().toList());
        String items = progress == null ? joinItems(command.preparationItems(), "准备未完成时至少记录一项缺项")
                : progress.encode();
        String description = requireText(command.preparationDescription(), "准备说明不能为空");
        LocalDateTime now = TimeUtil.now();
        DebugOrder order = newOrder(machine, product, process, command.programDescription(),
                command.expectedAt(), command.remark(), operator.userId());
        DebugOrder saved = debugOrderRepository.save(order);
        String orderNo = order.getOrderNo();

        if (source != null) {
            auditService.record(AuditCommand.builder()
                    .businessType(AuditBusinessType.DEBUG)
                    .businessNo(source.getOrderNo())
                    .action(REBUILD_EVENT)
                    .previousState(source.getStatus().name())
                    .nextState(source.getStatus().name())
                    .newBizNo(orderNo)
                    .reason(source.getVoidReason())
                    .requestId(command.requestId())
                    .occurredAt(now)
                    .build());
        }
        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.DEBUG)
                .businessNo(orderNo)
                .action(source == null ? "CREATE" : "CREATE_FROM_VOID")
                .targetRecord(source == null ? null : source.getOrderNo())
                .nextState(saved.getStatus().name())
                .reason(source == null ? description : source.getVoidReason())
                .detail(progress == null ? items : "已准备项目：" + progress.display())
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        debugPrepRecordRepository.save(DebugPrepRecord.of(orderNo, PreparationStatus.UNFINISHED, items, description,
                null, operator.userId(), operator.snapshot(), now, event.getOperationNo()));

        notificationService.openTodo(new TodoCommand(operator.userId(), TodoType.DEBUG_PREP,
                AuditBusinessType.DEBUG, orderNo));

        return DebugActionResult.of(saved, event.getOperationNo(), now);
    }

    /**
     * 创建必备条件已齐备的新单并直接派发。准备记录只保留主任实际确认的项目。
     */
    @Transactional
    public DebugActionResult createReady(DebugReadyOrderCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireDirector(operator);
        if (!ClientType.APP.name().equals(operator.clientType())
                || !operator.hasPermissions(WorkOrderPermissions.CREATE_AND_PUBLISH_DEBUG)) {
            throw new ForbiddenException("App 新单直接派发需要调试单创建和派发权限");
        }
        String requestId = requireText(command.requestId(), "请求标识不能为空");
        String key = scopedRequestKey(operator, requestId);
        return idempotencyService.executeReserved(key, ACTION_CREATE_AND_PUBLISH, operator, DebugActionResult.class, () -> {
            Machine machine = requireMachine(command.machineId(), operator.workshopId());
            Product product = requireProduct(command.productId());
            ProcessInfo process = requireProcess(command.processId());
            requireProductProcess(product, process);
            Assignee assignee = resolveAssignee(command.assignType().name(), command.assigneeId(), operator.workshopId());
            DebugOrder order = newOrder(machine, product, process, command.programDescription(),
                    command.expectedAt(), command.remark(), operator.userId());
            String items = DebugPreparation.confirmed(command.otherItemsReady());
            return publishFirstDispatch(order, assignee, items, normalize(command.preparationDescription()),
                    operator, requestId, true);
        });
    }

    private DebugOrder newOrder(Machine machine, Product product, ProcessInfo process, String programDescription,
                                String expectedAt, String remark, Long operatorId) {
        LocalDateTime expectedTime = parseDateTime(expectedAt, "期望完成时间");
        return DebugOrder.pendingPrep(sequenceService.nextOrderNo(), machine.getFactoryId(), machine.getWorkshopId(),
                machine.getLineId(), machine.getId(), machine.getCode(), machine.getName(),
                product.getId(), product.getModel(), process.getId(), process.getName(),
                normalize(programDescription), expectedTime, normalize(remark), operatorId);
    }

    private String scopedRequestKey(OperatorContext operator, String requestId) {
        // 幂等结果按操作账号与原车间隔离。固定长度的摘要适配现有请求键字段。
        String scopedId = operator.userId() + ":" + operator.workshopId() + ":" + requestId;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(scopedId.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法生成调试单请求标识", exception);
        }
    }

    // ------------------------------------------------------------------
    // 确认准备完成并派发
    // ------------------------------------------------------------------

    /**
     * 确认准备完成并派发：追加准备确认与派发批次，首次派发写入首次派单时间。
     */
    @Transactional
    public DebugActionResult publish(DebugPublishCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireDirector(operator);
        DebugOrder order = requireOrder(command.orderNo());
        requireWorkshopScope(operator, order);
        // 保留既有请求键和动作标识，使旧版已完成发布的请求继续回放原始结果。
        String requestId = requireText(command.requestId(), "请求标识不能为空");
        DebugActionResult result = idempotencyService.executeReserved(requestId, ACTION_PUBLISH, operator,
                DebugActionResult.class, () -> doPublish(command, operator, order));
        if (!order.getOrderNo().equals(result.orderNo())) {
            throw new BusinessConflictException("该请求标识已用于其他调试单");
        }
        return result;
    }

    private DebugActionResult doPublish(DebugPublishCommand command, OperatorContext operator, DebugOrder order) {
        requireVersion(order, command.businessVersion());
        if (DebugOrderStatus.PENDING_PREP != order.getStatus()) {
            throw new BusinessConflictException("当前状态不允许确认准备并派发");
        }
        if (null != order.getFirstDispatchedAt() || order.getCurrentDispatchNo() > 0) {
            throw new BusinessConflictException("该调试单已派发过，现场反馈后的重派请使用重派动作");
        }
        if (!debugFeedbackRepository.findByOrderNoAndHandledFalseOrderByFeedbackAtAscIdAsc(order.getOrderNo()).isEmpty()) {
            throw new BusinessConflictException("存在未处理的现场反馈，请使用重派动作");
        }

        String items = DebugPreparation.confirmed(command.preparationItems());
        Assignee assignee = resolveAssignee(command.assignType(), command.assigneeId(), order.getWorkshopId());
        String description = normalize(command.preparationDescription());
        return publishFirstDispatch(order, assignee, items, description, operator, command.requestId(), false);
    }

    /** 既有待准备单和已齐备新单共用首次派发批次、轮次和通知逻辑。 */
    private DebugActionResult publishFirstDispatch(DebugOrder order, Assignee assignee, String items, String description,
                                                   OperatorContext operator, String requestId, boolean newOrder) {
        String previousState = newOrder ? null : order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        int dispatchNo = order.getCurrentDispatchNo() + 1;

        order.confirmPreparation(PreparationStatus.COMPLETED);
        order.dispatch(dispatchNo, assignee.user().getId(), userSnapshot(assignee.user()), now);
        order.touch(operator.userId(), now);
        // 两个不同请求同时发布同一待准备单时，先校验主单乐观锁，再写派发历史。
        DebugOrder saved = newOrder ? debugOrderRepository.save(order) : debugOrderRepository.saveAndFlush(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.DEBUG)
                .businessNo(order.getOrderNo())
                .action(newOrder ? "CREATE_AND_PUBLISH" : "PUBLISH")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .detail(JsonUtil.writeAsString(Map.of(
                        "dispatchNo", dispatchNo,
                        "assignType", assignee.assignType().name(),
                        "assigneeId", assignee.user().getId())))
                .requestId(requestId)
                .occurredAt(now)
                .build());

        debugPrepRecordRepository.save(DebugPrepRecord.of(order.getOrderNo(), PreparationStatus.COMPLETED, items,
                description, null, operator.userId(), operator.snapshot(), now, event.getOperationNo()));
        debugDispatchRepository.save(DebugDispatch.of(order.getOrderNo(), dispatchNo, assignee.assignType(),
                assignee.user().getId(), userSnapshot(assignee.user()), assignee.candidateSnapshot(),
                operator.userId(), operator.snapshot(), now, event.getOperationNo()));
        ensureRound(order.getOrderNo(), saved.getCurrentRoundNo(), dispatchNo, RoundReasonType.FIRST,
                null, null, null, event.getOperationNo());

        if (!newOrder) {
            notificationService.closeTodos(TodoType.DEBUG_PREP, order.getOrderNo(), TodoStatus.DONE);
        }
        notifyDispatch(event.getOperationNo(), saved, assignee.user().getId(), dispatchNo);

        return DebugActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 处理现场反馈并原单重派
    // ------------------------------------------------------------------

    /**
     * 补齐准备并原单重派：保留单号、首次派单时间、旧照片以及当前调试轮和返工标记。
     */
    @Transactional
    public DebugActionResult reissue(DebugReissueCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireDirector(operator);
        return idempotencyService.execute(command.requestId(), ACTION_REISSUE, DebugActionResult.class,
                () -> doReissue(command, operator));
    }

    private DebugActionResult doReissue(DebugReissueCommand command, OperatorContext operator) {
        DebugOrder order = requireOrder(command.orderNo());
        requireWorkshopScope(operator, order);
        requireVersion(order, command.businessVersion());
        if (DebugOrderStatus.PENDING_PREP != order.getStatus()) {
            throw new BusinessConflictException("仅待准备状态可处理现场反馈并重派");
        }
        DebugFeedback feedback = debugFeedbackRepository.findByFeedbackNo(requireText(command.feedbackNo(), "现场反馈编号不能为空"))
                .orElseThrow(() -> new ServiceException("现场反馈不存在"));
        if (!feedback.getOrderNo().equals(order.getOrderNo())) {
            throw new ServiceException("现场反馈不属于该调试单");
        }
        if (Boolean.TRUE.equals(feedback.getHandled())) {
            throw new BusinessConflictException("该现场反馈已处理");
        }

        String items = DebugPreparation.confirmed(command.preparationItems());
        String resolution = requireText(command.resolutionDescription(), "准备处理说明不能为空");
        Assignee assignee = resolveAssignee(command.assignType(), command.assigneeId(), order.getWorkshopId());
        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        int dispatchNo = order.getCurrentDispatchNo() + 1;

        order.confirmPreparation(PreparationStatus.COMPLETED);
        order.dispatch(dispatchNo, assignee.user().getId(), userSnapshot(assignee.user()), now);
        order.touch(operator.userId(), now);
        DebugOrder saved = debugOrderRepository.save(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.DEBUG)
                .businessNo(order.getOrderNo())
                .action("REISSUE")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .targetRecord(feedback.getFeedbackNo())
                .reason(resolution)
                .detail(JsonUtil.writeAsString(Map.of(
                        "dispatchNo", dispatchNo,
                        "assignType", assignee.assignType().name(),
                        "assigneeId", assignee.user().getId())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        debugPrepRecordRepository.save(DebugPrepRecord.of(order.getOrderNo(), PreparationStatus.COMPLETED, items,
                resolution, feedback.getFeedbackNo(), operator.userId(), operator.snapshot(), now,
                event.getOperationNo()));
        debugDispatchRepository.save(DebugDispatch.of(order.getOrderNo(), dispatchNo, assignee.assignType(),
                assignee.user().getId(), userSnapshot(assignee.user()), assignee.candidateSnapshot(),
                operator.userId(), operator.snapshot(), now, event.getOperationNo()));
        feedback.markHandled(operator.userId(), now, resolution, dispatchNo);
        debugFeedbackRepository.save(feedback);

        notificationService.closeTodos(TodoType.DEBUG_FEEDBACK_HANDLE, order.getOrderNo(), TodoStatus.DONE);
        notificationService.closeTodos(TodoType.DEBUG_PREP, order.getOrderNo(), TodoStatus.DONE);
        notifyDispatch(event.getOperationNo(), saved, assignee.user().getId(), dispatchNo);

        return DebugActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 接单
    // ------------------------------------------------------------------

    /**
     * 接单：本人只能接受当前派发批次，重派后旧批次请求按冲突拒绝。
     */
    @Transactional
    public DebugActionResult accept(DebugAcceptCommand command) {
        OperatorContext operator = currentOperatorService.current();
        if (!operator.has(BizRole.DEBUGGER)) {
            throw new ForbiddenException("仅调试员可接单");
        }
        return idempotencyService.execute(command.requestId(), ACTION_ACCEPT, DebugActionResult.class,
                () -> doAccept(command, operator));
    }

    private DebugActionResult doAccept(DebugAcceptCommand command, OperatorContext operator) {
        DebugOrder order = requireOrder(command.orderNo());
        requireWorkshopScope(operator, order);
        requireVersion(order, command.businessVersion());
        if (DebugOrderStatus.WAIT_ACCEPT != order.getStatus()) {
            throw new BusinessConflictException("当前状态不允许接单");
        }
        requireCurrentAssignee(order, operator);
        requireCurrentDispatch(order, command.dispatchNo());
        DebugDispatch dispatch = debugDispatchRepository
                .findByOrderNoAndDispatchNo(order.getOrderNo(), command.dispatchNo())
                .orElseThrow(() -> new ServiceException("派发批次不存在"));
        DebugRound round = requireRound(order.getOrderNo(), order.getCurrentRoundNo());

        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        DebugOrderStatus nextStatus = RoundReasonType.FIRST == round.getReasonType()
                ? DebugOrderStatus.DEBUGGING
                : DebugOrderStatus.REWORKING;
        order.accept(nextStatus);
        order.touch(operator.userId(), now);
        DebugOrder saved = debugOrderRepository.save(order);
        dispatch.markAccepted(operator.userId(), now);
        debugDispatchRepository.save(dispatch);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.DEBUG)
                .businessNo(order.getOrderNo())
                .action("ACCEPT")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .detail(JsonUtil.writeAsString(Map.of(
                        "dispatchNo", command.dispatchNo(),
                        "roundNo", round.getRoundNo())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        notificationService.closeTodo(operator.userId(), TodoType.DEBUG_ACCEPT, order.getOrderNo(), TodoStatus.DONE);

        return DebugActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 现场准备不足反馈
    // ------------------------------------------------------------------

    /**
     * 现场准备不足反馈：原单回到待准备，当前批次停止继续送检，此前凭证全部保留。
     */
    @Transactional
    public DebugActionResult feedback(DebugFeedbackCommand command) {
        OperatorContext operator = currentOperatorService.current();
        if (!operator.has(BizRole.DEBUGGER)) {
            throw new ForbiddenException("仅调试员可提交现场反馈");
        }
        return idempotencyService.execute(command.requestId(), ACTION_FEEDBACK, DebugActionResult.class,
                () -> doFeedback(command, operator));
    }

    private DebugActionResult doFeedback(DebugFeedbackCommand command, OperatorContext operator) {
        // 与本次反馈照共用主单锁，提交后该派次即退出可反馈状态，不能再关联另一条反馈。
        DebugOrder order = lockWorkshopOrder(command.orderNo(), operator);
        requireWorkshopScope(operator, order);
        requireVersion(order, command.businessVersion());
        if (!FEEDBACK_ALLOWED.contains(order.getStatus())) {
            throw new BusinessConflictException("当前状态不允许提交现场反馈");
        }
        requireCurrentAssignee(order, operator);
        requireCurrentDispatch(order, command.dispatchNo());
        requireCurrentRound(order, command.roundNo());
        DebugRound round = requireRound(order.getOrderNo(), order.getCurrentRoundNo());
        if (round.isSubmitted() || round.isJudged()) {
            throw new BusinessConflictException("当前轮已送检，不能再提交现场反馈");
        }

        String items = joinItems(command.items(), "至少选择一项条件不足项");
        String description = requireText(command.description(), "现场具体说明不能为空");
        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        String feedbackNo = sequenceService.nextFeedbackNo();

        order.backToPendingPrep();
        order.touch(operator.userId(), now);
        DebugOrder saved = debugOrderRepository.save(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.DEBUG)
                .businessNo(order.getOrderNo())
                .action("FEEDBACK")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(description)
                .detail(items)
                .newBizNo(feedbackNo)
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        debugFeedbackRepository.save(DebugFeedback.of(feedbackNo, order.getOrderNo(), command.dispatchNo(),
                command.roundNo(), items, description, operator.userId(), operator.snapshot(), now,
                event.getOperationNo()));

        notificationService.closeTodo(operator.userId(), TodoType.DEBUG_ACCEPT, order.getOrderNo(), TodoStatus.INVALID);
        List<Long> directors = roleUserIds(order.getWorkshopId(), BizRole.WORKSHOP_DIRECTOR);
        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(directors)
                .type(MessageType.DEBUG_PREP_SHORTAGE)
                .title(String.format("调试单 %s 现场准备不足", order.getOrderNo()))
                .summary(String.format("机台 %s 缺项：%s", order.getMachineCode(), items))
                .bizType(AuditBusinessType.DEBUG)
                .bizNo(order.getOrderNo())
                .roundNo(order.getCurrentRoundNo())
                .build());
        directors.forEach(directorId -> notificationService.openTodo(new TodoCommand(directorId,
                TodoType.DEBUG_FEEDBACK_HANDLE, AuditBusinessType.DEBUG, order.getOrderNo())));

        return DebugActionResult.of(saved, event.getOperationNo(), now, feedbackNo);
    }

    // ------------------------------------------------------------------
    // 提交送检
    // ------------------------------------------------------------------

    /**
     * 提交调试结果：校验本批次与本轮照片齐全后进入待检验，并通知本车间检验员。
     */
    @Transactional
    public DebugActionResult submit(DebugSubmitCommand command) {
        OperatorContext operator = currentOperatorService.current();
        if (!operator.has(BizRole.DEBUGGER) || operator.workshopId() == null) {
            throw new ForbiddenException("仅调试员可提交送检");
        }
        return idempotencyService.execute(command.requestId(), ACTION_SUBMIT, DebugActionResult.class,
                () -> doSubmit(command, operator));
    }

    private DebugActionResult doSubmit(DebugSubmitCommand command, OperatorContext operator) {
        DebugOrder order = lockWorkshopOrder(command.orderNo(), operator);
        requireVersion(order, command.businessVersion());
        if (!order.getStatus().isExecuting()) {
            throw new BusinessConflictException("当前状态不允许提交送检");
        }
        requireCurrentAssignee(order, operator);
        requireCurrentDispatch(order, command.dispatchNo());
        requireCurrentRound(order, command.roundNo());
        DebugRound round = lockCurrentRound(order);
        if (round.isSubmitted() || round.isJudged()) {
            throw new BusinessConflictException("当前轮已送检或判定，不重复创建待检项");
        }
        requirePhotos(order, round);

        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        round.submit(order.getCurrentDispatchNo(), operator.userId(), operator.snapshot(), now, normalize(command.description()));
        debugRoundRepository.save(round);
        order.submitForInspect();
        order.touch(operator.userId(), now);
        DebugOrder saved = debugOrderRepository.save(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.DEBUG)
                .businessNo(order.getOrderNo())
                .action("SUBMIT")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .detail(JsonUtil.writeAsString(Map.of(
                        "dispatchNo", command.dispatchNo(),
                        "roundNo", round.getRoundNo())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        List<Long> inspectors = roleUserIds(order.getWorkshopId(), BizRole.INSPECTOR);
        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(inspectors)
                .type(MessageType.DEBUG_WAIT_INSPECT)
                .title(String.format("调试单 %s 待检", order.getOrderNo()))
                .summary(String.format("产品 %s 工序 %s 机台 %s 第 %d 轮待检",
                        order.getProductModel(), order.getProcessName(), order.getMachineCode(), round.getRoundNo()))
                .bizType(AuditBusinessType.DEBUG)
                .bizNo(order.getOrderNo())
                .roundNo(round.getRoundNo())
                .build());
        inspectors.forEach(inspectorId -> notificationService.openTodo(new TodoCommand(inspectorId,
                TodoType.DEBUG_INSPECT_CLAIM, AuditBusinessType.DEBUG, order.getOrderNo())));

        return DebugActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 领取检验
    // ------------------------------------------------------------------

    /**
     * 领取检验：首个成功者占有当前轮判定权，其余人当前轮不能判定。
     */
    @Transactional
    public DebugActionResult claim(DebugClaimCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireAppInspector(operator);
        return idempotencyService.execute(command.requestId(), ACTION_CLAIM, DebugActionResult.class,
                () -> doClaim(command, operator));
    }

    private DebugActionResult doClaim(DebugClaimCommand command, OperatorContext operator) {
        DebugOrder order = lockWorkshopOrder(command.orderNo(), operator);
        requireVersion(order, command.businessVersion());
        if (DebugOrderStatus.WAIT_INSPECT != order.getStatus()) {
            throw new BusinessConflictException("当前状态不允许领取检验");
        }
        requireCurrentRound(order, command.roundNo());
        DebugRound round = lockCurrentRound(order);
        if (!round.isSubmitted()) {
            throw new BusinessConflictException("当前轮尚未送检，不能领取");
        }
        if (round.isJudged()) {
            throw new BusinessConflictException("当前轮已产生有效结论");
        }
        if (round.isClaimed()) {
            if (round.getClaimedBy().equals(operator.userId())) {
                return DebugActionResult.of(order, round.getOperationNo(), round.getClaimedAt());
            }
            throw new BusinessConflictException("该轮已被其他检验员领取");
        }

        LocalDateTime now = TimeUtil.now();
        round.claim(operator.userId(), operator.snapshot(), now);
        debugRoundRepository.save(round);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.INSPECTION)
                .businessNo(order.getOrderNo())
                .action("CLAIM")
                .detail(JsonUtil.writeAsString(Map.of("roundNo", round.getRoundNo())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        notificationService.invalidateOthers(TodoType.DEBUG_INSPECT_CLAIM, order.getOrderNo(), operator.userId());
        notificationService.openTodo(new TodoCommand(operator.userId(), TodoType.DEBUG_INSPECT_JUDGE,
                AuditBusinessType.DEBUG, order.getOrderNo()));

        return DebugActionResult.of(order, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 检验判定
    // ------------------------------------------------------------------

    /**
     * 提交判定：合格结单，不合格新增返工轮并通知原调试员；同轮只产生一次有效结论。
     */
    @Transactional
    public DebugActionResult inspect(DebugInspectCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireAppInspector(operator);
        return idempotencyService.execute(command.requestId(), ACTION_INSPECT, DebugActionResult.class,
                () -> doInspect(command, operator));
    }

    private DebugActionResult doInspect(DebugInspectCommand command, OperatorContext operator) {
        DebugOrder order = lockWorkshopOrder(command.orderNo(), operator);
        requireVersion(order, command.businessVersion());
        if (DebugOrderStatus.WAIT_INSPECT != order.getStatus()) {
            throw new BusinessConflictException("当前状态不允许提交判定");
        }
        requireCurrentRound(order, command.roundNo());
        DebugRound round = lockCurrentRound(order);
        if (round.isJudged()) {
            throw new BusinessConflictException("当前轮已产生有效结论");
        }
        if (!round.isClaimed() || !round.getClaimedBy().equals(operator.userId())) {
            throw new ForbiddenException("只有当前轮领取人可以提交判定");
        }

        InspectionResult result = InspectionResult.of(command.result());
        List<DebugDefectCommand> defects = null == command.defects() ? List.of() : command.defects();
        if (InspectionResult.UNQUALIFIED == result && defects.isEmpty()) {
            throw new ServiceException("不合格判定至少提交一条完整尺寸明细");
        }
        if (InspectionResult.QUALIFIED == result && !defects.isEmpty()) {
            throw new ServiceException("合格判定不能提交不合格尺寸明细");
        }
        requireEvidenceLimit(order.getOrderNo(), round.getRoundNo());

        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        round.inspect(result, operator.userId(), operator.snapshot(), now, normalize(command.remark()));
        debugRoundRepository.save(round);
        saveDefects(order.getOrderNo(), round.getRoundNo(), defects);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.INSPECTION)
                .businessNo(order.getOrderNo())
                .action("INSPECT")
                .previousState(previousState)
                .detail(JsonUtil.writeAsString(Map.of(
                        "roundNo", round.getRoundNo(),
                        "result", result.name(),
                        "defectCount", defects.size())))
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        notificationService.closeTodo(operator.userId(), TodoType.DEBUG_INSPECT_JUDGE, order.getOrderNo(), TodoStatus.DONE);
        notificationService.closeTodos(TodoType.DEBUG_INSPECT_CLAIM, order.getOrderNo(), TodoStatus.DONE);

        DebugOrder saved;
        if (InspectionResult.QUALIFIED == result) {
            order.complete(now);
            order.touch(operator.userId(), now);
            saved = debugOrderRepository.save(order);
            return DebugActionResult.of(saved, event.getOperationNo(), now);
        }

        int nextRoundNo = order.getCurrentRoundNo() + 1;
        order.startRework(nextRoundNo);
        order.touch(operator.userId(), now);
        saved = debugOrderRepository.save(order);
        ensureRound(order.getOrderNo(), nextRoundNo, order.getCurrentDispatchNo(), RoundReasonType.REWORK,
                null, null, null, event.getOperationNo());

        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(null == saved.getCurrentAssigneeId() ? List.of() : List.of(saved.getCurrentAssigneeId()))
                .type(MessageType.DEBUG_UNQUALIFIED)
                .title(String.format("调试单 %s 检验不合格", order.getOrderNo()))
                .summary(String.format("第 %d 轮不合格，共 %d 条尺寸明细，请返工后重新送检",
                        round.getRoundNo(), defects.size()))
                .bizType(AuditBusinessType.DEBUG)
                .bizNo(order.getOrderNo())
                .roundNo(nextRoundNo)
                .build());

        return DebugActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 作废
    // ------------------------------------------------------------------

    /**
     * 作废：仅非终态可作废，原因必填，原内容与历轮记录全部保留。
     */
    @Transactional
    public DebugActionResult voidOrder(DebugVoidCommand command) {
        OperatorContext operator = currentOperatorService.current();
        requireDirector(operator);
        return idempotencyService.execute(command.requestId(), ACTION_VOID, DebugActionResult.class,
                () -> doVoid(command, operator));
    }

    private DebugActionResult doVoid(DebugVoidCommand command, OperatorContext operator) {
        DebugOrder order = requireOrder(command.orderNo());
        requireWorkshopScope(operator, order);
        requireVersion(order, command.businessVersion());
        if (order.getStatus().isTerminal()) {
            throw new BusinessConflictException("终态单据不能作废");
        }
        String reason = requireText(command.reason(), "作废原因不能为空");
        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();

        order.voidOrder(reason, operator.userId(), now);
        order.touch(operator.userId(), now);
        DebugOrder saved = debugOrderRepository.save(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.DEBUG)
                .businessNo(order.getOrderNo())
                .action("VOID")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .reason(reason)
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        closeAllTodos(order.getOrderNo());
        List<Long> recipients = new ArrayList<>(roleUserIds(order.getWorkshopId(), BizRole.WORKSHOP_DIRECTOR));
        if (null != saved.getCurrentAssigneeId()) {
            recipients.add(saved.getCurrentAssigneeId());
        }
        notificationService.notify(NotifyCommand.builder()
                .eventNo(event.getOperationNo())
                .recipientIds(recipients)
                .type(MessageType.VOID_OR_CORRECTION)
                .title(String.format("调试单 %s 已作废", order.getOrderNo()))
                .summary(reason)
                .bizType(AuditBusinessType.DEBUG)
                .bizNo(order.getOrderNo())
                .roundNo(saved.getCurrentRoundNo())
                .build());

        return DebugActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 追加判错纠错轮
    // ------------------------------------------------------------------

    /**
     * 追加判错纠错轮：旧结论保留，按纠错类型追加执行轮或检验轮。
     */
    @Transactional
    public DebugActionResult correction(DebugCorrectionCommand command) {
        OperatorContext operator = currentOperatorService.current();
        return idempotencyService.execute(command.requestId(), ACTION_CORRECTION, DebugActionResult.class,
                () -> doCorrection(command, operator));
    }

    private DebugActionResult doCorrection(DebugCorrectionCommand command, OperatorContext operator) {
        DebugOrder order = requireOrder(command.orderNo());
        requireWorkshopScope(operator, order);
        requireVersion(order, command.businessVersion());
        if (DebugOrderStatus.VOIDED == order.getStatus()) {
            throw new BusinessConflictException("已作废单据不能追加纠错轮");
        }
        DebugRound related = debugRoundRepository
                .findByOrderNoAndRoundNo(order.getOrderNo(), command.relatedRoundNo())
                .orElseThrow(() -> new ServiceException("被纠错的轮次不存在"));
        if (!related.isJudged()) {
            throw new ServiceException("被纠错的轮次尚无判定结论");
        }
        requireCorrectionPermission(operator, related);
        requireJudgedHistory(order);

        String correctionType = requireText(command.correctionType(), "纠错类型不能为空").toUpperCase();
        if (!CORRECTION_EXECUTE.equals(correctionType) && !CORRECTION_INSPECT.equals(correctionType)) {
            throw new ServiceException("纠错类型只支持 EXECUTE 或 INSPECT");
        }
        if (CORRECTION_EXECUTE.equals(correctionType) && null == order.getCurrentAssigneeId()) {
            throw new ServiceException("该调试单尚无被派调试员，无法追加执行轮");
        }
        String reason = requireText(command.reason(), "纠错原因不能为空");
        String previousState = order.getStatus().name();
        LocalDateTime now = TimeUtil.now();
        int nextRoundNo = order.getCurrentRoundNo() + 1;

        DebugOrderStatus nextStatus = CORRECTION_EXECUTE.equals(correctionType)
                ? DebugOrderStatus.REWORKING
                : DebugOrderStatus.WAIT_INSPECT;
        order.startCorrection(nextRoundNo, nextStatus);
        order.touch(operator.userId(), now);
        DebugOrder saved = debugOrderRepository.save(order);

        BizEvent event = auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.DEBUG)
                .businessNo(order.getOrderNo())
                .action("CORRECTION")
                .previousState(previousState)
                .nextState(saved.getStatus().name())
                .targetRecord("ROUND-" + related.getRoundNo())
                .reason(reason)
                .newBizNo("ROUND-" + nextRoundNo)
                .requestId(command.requestId())
                .occurredAt(now)
                .build());

        DebugRound nextRound = ensureRound(order.getOrderNo(), nextRoundNo, order.getCurrentDispatchNo(),
                RoundReasonType.CORRECTION, null, reason, related.getRoundNo(), event.getOperationNo());

        if (CORRECTION_INSPECT.equals(correctionType)) {
            nextRound.submit(order.getCurrentDispatchNo(), operator.userId(), operator.snapshot(), now, null);
            debugRoundRepository.save(nextRound);
            List<Long> inspectors = roleUserIds(order.getWorkshopId(), BizRole.INSPECTOR);
            notificationService.notify(NotifyCommand.builder()
                    .eventNo(event.getOperationNo())
                    .recipientIds(inspectors)
                    .type(MessageType.DEBUG_WAIT_INSPECT)
                    .title(String.format("调试单 %s 纠错待检", order.getOrderNo()))
                    .summary(String.format("第 %d 轮为误判纠错轮，原因：%s", nextRoundNo, reason))
                    .bizType(AuditBusinessType.DEBUG)
                    .bizNo(order.getOrderNo())
                    .roundNo(nextRoundNo)
                    .build());
            inspectors.forEach(inspectorId -> notificationService.openTodo(new TodoCommand(inspectorId,
                    TodoType.DEBUG_INSPECT_CLAIM, AuditBusinessType.DEBUG, order.getOrderNo())));
        } else {
            notificationService.notify(NotifyCommand.builder()
                    .eventNo(event.getOperationNo())
                    .recipientIds(List.of(saved.getCurrentAssigneeId()))
                    .type(MessageType.VOID_OR_CORRECTION)
                    .title(String.format("调试单 %s 追加纠错执行轮", order.getOrderNo()))
                    .summary(String.format("第 %d 轮为误判纠错轮，原因：%s", nextRoundNo, reason))
                    .bizType(AuditBusinessType.DEBUG)
                    .bizNo(order.getOrderNo())
                    .roundNo(nextRoundNo)
                    .build());
        }

        return DebugActionResult.of(saved, event.getOperationNo(), now);
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /**
     * 调试单列表：先按角色与车间收敛范围，再叠加筛选条件；
     * 已派发按首次派单日期排序，未派待准备按创建日期并排在末尾。
     */
    @Transactional(readOnly = true)
    public Page<DebugOrderDTO> query(Request<DebugQueryCommand> request) {
        OperatorContext operator = currentOperatorService.current();
        Long workshopId = resolveReadWorkshop(operator);
        Long assigneeId = resolveForcedAssignee(operator);
        // MySQL 降序将未派发单据排在末尾，沿用数据库顺序以兼容 Criteria 分页。
        Sort sort = Sort.by(Sort.Order.desc("firstDispatchedAt"), Sort.Order.desc("id"));
        return debugOrderRepository
                .findAll(debugOrderRepository.toSpecification(workshopId, assigneeId, request.body()),
                        PageRequest.of(request.page() - 1, request.size(), sort))
                .map(DebugOrderDTO::of);
    }

    /**
     * 调试单详情：打开时按当前权限重新校验，历史记录全部保留。
     */
    @Transactional(readOnly = true)
    public DebugOrderDetailDTO detail(DebugDetailCommand command) {
        OperatorContext operator = currentOperatorService.current();
        DebugOrder order = requireOrder(command.orderNo());
        requireReadScope(operator, order);

        List<DebugFeedback> feedbacks = debugFeedbackRepository
                .findByOrderNoOrderByFeedbackAtAscIdAsc(order.getOrderNo());
        List<DebugDefect> defects = debugDefectRepository.findByOrderNoOrderByRoundNoAscSeqAsc(order.getOrderNo());
        Map<Integer, List<DebugDefectDTO>> defectsByRound = defects.stream()
                .collect(Collectors.groupingBy(DebugDefect::getRoundNo, LinkedHashMap::new,
                        Collectors.mapping(DebugDefectDTO::of, Collectors.toList())));

        List<AttachmentDTO> attachments = new ArrayList<>(attachmentRepository
                .findByBizTypeAndBizNoOrderByUploadedAtAscIdAsc(AttachmentBizType.DEBUG, order.getOrderNo())
                .stream().map(AttachmentDTO::of).toList());
        feedbacks.forEach(feedback -> attachments.addAll(attachmentRepository
                .findByBizTypeAndBizNoOrderByUploadedAtAscIdAsc(AttachmentBizType.FEEDBACK, feedback.getFeedbackNo())
                .stream().map(AttachmentDTO::of).toList()));

        return new DebugOrderDetailDTO(
                DebugOrderDTO.of(order),
                debugPrepRecordRepository.findByOrderNoOrderByConfirmedAtAscIdAsc(order.getOrderNo())
                        .stream().map(DebugPreparation::toDTO).toList(),
                debugDispatchRepository.findByOrderNoOrderByDispatchNoAsc(order.getOrderNo())
                        .stream().map(DebugDispatchDTO::of).toList(),
                feedbacks.stream().map(feedback -> DebugFeedbackDTO.of(feedback, attachments)).toList(),
                debugRoundRepository.findByOrderNoOrderByRoundNoAsc(order.getOrderNo()).stream()
                        .map(round -> DebugRoundDTO.of(round, feedbacks,
                                defectsByRound.getOrDefault(round.getRoundNo(), List.of())))
                        .toList(),
                attachments,
                auditService.trace(AuditBusinessType.DEBUG, order.getOrderNo())
        );
    }

    /**
     * 派单候选：只返回本车间启用中的调试员，停用账号不进入候选集。
     */
    @Transactional(readOnly = true)
    public List<UserAccountDTO> candidates() {
        OperatorContext operator = currentOperatorService.current();
        requireDirector(operator);
        return userRepository
                .findEnabledByWorkshopAndRoleIds(operator.workshopId(), List.of(BizRole.DEBUGGER.getRoleId()))
                .stream().map(UserAccountDTO::of).toList();
    }

    /**
     * 本车间待检池。主任在 Web 可查看全车间的领取进度，检验员只看未领取和本人领取的任务。
     */
    @Transactional(readOnly = true)
    public Page<InspectionPoolDTO> inspectionPool(Request<InspectionPoolCommand> request) {
        OperatorContext operator = currentOperatorService.current();
        boolean directorView = operator.has(BizRole.WORKSHOP_DIRECTOR) && ClientType.WEB.name().equals(operator.clientType());
        if (operator.workshopId() == null || (!directorView && !operator.has(BizRole.INSPECTOR))) {
            throw new ForbiddenException("仅本车间检验员和 Web 端车间主任可查询待检池");
        }
        Sort sort = Sort.by(Sort.Order.desc("submittedAt"), Sort.Order.desc("id"));
        Page<DebugRound> page = debugRoundRepository.findAll(
                debugRoundRepository.toPoolSpecification(operator.workshopId(), operator.userId(), directorView, request.body()),
                PageRequest.of(request.page() - 1, request.size(), sort));
        if (!page.hasContent()) {
            return new PageImpl<>(List.of(), page.getPageable(), page.getTotalElements());
        }
        Map<String, DebugOrder> orders = debugOrderRepository
                .findByOrderNoIn(page.getContent().stream().map(DebugRound::getOrderNo).distinct().toList())
                .stream().collect(Collectors.toMap(DebugOrder::getOrderNo, order -> order));
        return page.map(round -> InspectionPoolDTO.of(round,
                Objects.requireNonNull(orders.get(round.getOrderNo()), "调试单不存在"),
                operator.userId()));
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    private void notifyDispatch(String eventNo, DebugOrder order, Long assigneeId, int dispatchNo) {
        notificationService.notify(NotifyCommand.builder()
                .eventNo(eventNo)
                .recipientIds(List.of(assigneeId))
                .type(MessageType.DEBUG_DISPATCH)
                .title(String.format("调试单 %s 待接单", order.getOrderNo()))
                .summary(String.format("机台 %s 产品 %s 工序 %s，第 %d 批次待接单",
                        order.getMachineCode(), order.getProductModel(), order.getProcessName(), dispatchNo))
                .bizType(AuditBusinessType.DEBUG)
                .bizNo(order.getOrderNo())
                .roundNo(order.getCurrentRoundNo())
                .build());
        notificationService.openTodo(new TodoCommand(assigneeId, TodoType.DEBUG_ACCEPT,
                AuditBusinessType.DEBUG, order.getOrderNo()));
    }

    private void closeAllTodos(String orderNo) {
        notificationService.closeTodos(TodoType.DEBUG_PREP, orderNo, TodoStatus.INVALID);
        notificationService.closeTodos(TodoType.DEBUG_ACCEPT, orderNo, TodoStatus.INVALID);
        notificationService.closeTodos(TodoType.DEBUG_FEEDBACK_HANDLE, orderNo, TodoStatus.INVALID);
        notificationService.closeTodos(TodoType.DEBUG_INSPECT_CLAIM, orderNo, TodoStatus.INVALID);
        notificationService.closeTodos(TodoType.DEBUG_INSPECT_JUDGE, orderNo, TodoStatus.INVALID);
    }

    private void saveDefects(String orderNo, Integer roundNo, List<DebugDefectCommand> defects) {
        if (defects.isEmpty()) {
            return;
        }
        List<DebugDefect> rows = new ArrayList<>();
        for (int index = 0; index < defects.size(); index++) {
            DebugDefectCommand row = defects.get(index);
            rows.add(DebugDefect.of(orderNo, roundNo, index + 1,
                    requireText(row.dimensionName(), "尺寸名称不能为空"),
                    requireText(row.standard(), "标准要求不能为空"),
                    requireText(row.measured(), "实测值不能为空")));
        }
        debugDefectRepository.saveAll(rows);
    }

    private void requirePhotos(DebugOrder order, DebugRound round) {
        // 反馈重派时轮次不变，轮次表记录的仍是开轮派次。两种照片都必须属于主单当前派次和本人。
        List<Attachment> photos = attachmentRepository.findForSubmissionByBizTypeAndBizNoAndRoundNo(
                        AttachmentBizType.DEBUG, order.getOrderNo(), round.getRoundNo()).stream()
                .filter(photo -> photo.getSyncStatus() == AttachmentSyncStatus.CONFIRMED)
                .filter(photo -> order.getCurrentDispatchNo().equals(photo.getDispatchNo()))
                .filter(photo -> order.getCurrentAssigneeId().equals(photo.getUploaderId()))
                .toList();
        if (photos.stream().noneMatch(photo -> photo.getStage() == AttachmentStage.PRODUCT)) {
            throw new ServiceException("本批次、本轮缺少本人提交的产品完工照，不能送检");
        }
        if (round.getReasonType() == RoundReasonType.FIRST && photos.stream().noneMatch(
                photo -> photo.getStage() == AttachmentStage.STATION && order.matchesStationCode(photo.getMachineCode()))) {
            throw new ServiceException("首轮送检必须上传本人本批次、本轮的工位照，机台水印须与调试单一致");
        }
    }

    private void requireEvidenceLimit(String orderNo, Integer roundNo) {
        List<Attachment> evidence = attachmentRepository
                .findByBizTypeAndBizNoAndStageAndRoundNoOrderByUploadedAtAscIdAsc(AttachmentBizType.DEBUG,
                        orderNo, AttachmentStage.EVIDENCE, roundNo);
        if (evidence.size() > 1) {
            throw new ServiceException("检验佐证照最多一张");
        }
    }

    private DebugRound ensureRound(String orderNo,
                                   Integer roundNo,
                                   Integer dispatchNo,
                                   RoundReasonType reasonType,
                                   String description,
                                   String correctionReason,
                                   Integer relatedRoundNo,
                                   String operationNo) {
        return debugRoundRepository.findByOrderNoAndRoundNo(orderNo, roundNo)
                .orElseGet(() -> debugRoundRepository.save(DebugRound.of(orderNo, roundNo, dispatchNo, reasonType,
                        description, correctionReason, relatedRoundNo, operationNo)));
    }

    /** 待检池的查询权限不授予领取、判定权，办理人必须是本车间的 App 检验员。 */
    private void requireAppInspector(OperatorContext operator) {
        if (!ClientType.APP.name().equals(operator.clientType()) || !operator.has(BizRole.INSPECTOR)
                || operator.workshopId() == null) {
            throw new ForbiddenException("仅本车间检验员可在 App 领取和判定");
        }
    }

    /** 现场反馈、送检、领取、判定统一先锁本车间主单，再核对版本、状态和当前轮次。 */
    private DebugOrder lockWorkshopOrder(String orderNo, OperatorContext operator) {
        return debugOrderRepository.findByOrderNoAndWorkshopId(requireText(orderNo, "调试单号不能为空"), operator.workshopId())
                .orElseThrow(() -> new ForbiddenException("调试单不存在或不属于本车间"));
    }

    /** 不同设备的请求标识不同，必须锁定同一轮后读取最新领取人，避免后到请求覆盖先到请求。 */
    private DebugRound lockCurrentRound(DebugOrder order) {
        return debugRoundRepository.findForUpdateByOrderNoAndRoundNo(order.getOrderNo(), order.getCurrentRoundNo())
                .orElseThrow(() -> new BusinessConflictException("当前调试轮次不存在"));
    }

    private DebugRound requireRound(String orderNo, Integer roundNo) {
        return debugRoundRepository.findByOrderNoAndRoundNo(orderNo, roundNo)
                .orElseThrow(() -> new ServiceException("调试轮次不存在"));
    }

    private Assignee resolveAssignee(String assignType, Long assigneeId, Long workshopId) {
        AssignType type = AssignType.of(assignType);
        List<UserInfo> candidates = userRepository.findEnabledByWorkshopAndRoleIds(workshopId,
                List.of(BizRole.DEBUGGER.getRoleId()));
        if (candidates.isEmpty()) {
            throw new ServiceException("本车间没有可派的启用调试员");
        }
        UserInfo assignee;
        if (AssignType.DESIGNATED == type) {
            if (null == assigneeId) {
                throw new ServiceException("指定派发必须选择被派调试员");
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

    private void requireCorrectionPermission(OperatorContext operator, DebugRound related) {
        boolean director = operator.has(BizRole.WORKSHOP_DIRECTOR);
        boolean originalInspector = operator.has(BizRole.INSPECTOR)
                && Objects.equals(related.getInspectedBy(), operator.userId());
        if (!director && !originalInspector) {
            throw new ForbiddenException("仅车间主任或原判定检验员可追加纠错轮");
        }
    }

    private void requireJudgedHistory(DebugOrder order) {
        if (DebugOrderStatus.QUALIFIED == order.getStatus()) {
            return;
        }
        DebugRound current = debugRoundRepository.findByOrderNoAndRoundNo(order.getOrderNo(), order.getCurrentRoundNo())
                .orElseThrow(() -> new ServiceException("调试轮次不存在"));
        if (!current.isJudged()) {
            throw new BusinessConflictException("当前轮尚未判定，不能追加纠错轮");
        }
    }

    private Machine requireMachine(Long machineId, Long workshopId) {
        Machine machine = machineRepository.findById(machineId)
                .orElseThrow(() -> new ServiceException("机台不存在"));
        if (!machine.getWorkshopId().equals(workshopId)) {
            throw new ForbiddenException("不能选择其他车间的机台");
        }
        if (AssetStatus.ENABLED != machine.getStatus()) {
            throw new ServiceException("机台已停用，不能用于派单");
        }
        return machine;
    }

    private Product requireProduct(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ServiceException("产品不存在"));
        if (AssetStatus.ENABLED != product.getStatus()) {
            throw new ServiceException("产品已停用，不能用于派单");
        }
        return product;
    }

    private ProcessInfo requireProcess(Long processId) {
        ProcessInfo process = processInfoRepository.findById(processId)
                .orElseThrow(() -> new ServiceException("工序不存在"));
        if (AssetStatus.ENABLED != process.getStatus()) {
            throw new ServiceException("工序已停用，不能用于派单");
        }
        return process;
    }

    private void requireProductProcess(Product product, ProcessInfo process) {
        if (!productProcessRepository.existsByProductIdAndProcessId(product.getId(), process.getId())) {
            throw new ServiceException("所选工序不属于该产品的可用工序");
        }
    }

    private DebugOrder requireOrder(String orderNo) {
        return debugOrderRepository.findByOrderNo(requireText(orderNo, "调试单号不能为空"))
                .orElseThrow(() -> new ServiceException("调试单不存在"));
    }

    private void requireDirector(OperatorContext operator) {
        if (!operator.has(BizRole.WORKSHOP_DIRECTOR)) {
            throw new ForbiddenException("仅本车间主任可办理该动作");
        }
        if (null == operator.workshopId()) {
            throw new ForbiddenException("当前账号未归属车间，无法办理业务");
        }
    }

    private void requireWorkshopScope(OperatorContext operator, DebugOrder order) {
        if (operator.isAdmin()) {
            return;
        }
        if (null == operator.workshopId() || !operator.workshopId().equals(order.getWorkshopId())) {
            throw new ForbiddenException("无权办理其他车间的调试单");
        }
    }

    private void requireReadScope(OperatorContext operator, DebugOrder order) {
        requireWorkshopScope(operator, order);
        if (operator.isAdmin() || operator.has(BizRole.WORKSHOP_DIRECTOR) || operator.has(BizRole.INSPECTOR)) {
            return;
        }
        boolean everAssigned = debugDispatchRepository.findByOrderNoOrderByDispatchNoAsc(order.getOrderNo())
                .stream().anyMatch(dispatch -> dispatch.getAssigneeId().equals(operator.userId()));
        if (!everAssigned) {
            throw new ForbiddenException("无权查看非本人经办的调试单");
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

    private Long resolveForcedAssignee(OperatorContext operator) {
        if (operator.isAdmin() || operator.has(BizRole.WORKSHOP_DIRECTOR) || operator.has(BizRole.INSPECTOR)) {
            return null;
        }
        return operator.userId();
    }

    private void requireVersion(DebugOrder order, Integer expected) {
        if (null == expected || !expected.equals(order.getBusinessVersion())) {
            throw new BusinessConflictException("单据已被他人更新，请刷新当前状态后重试");
        }
    }

    private void requireCurrentAssignee(DebugOrder order, OperatorContext operator) {
        if (!Objects.equals(order.getCurrentAssigneeId(), operator.userId())) {
            throw new ForbiddenException("只有当前被派调试员可以办理该动作");
        }
    }

    private void requireCurrentDispatch(DebugOrder order, Integer dispatchNo) {
        if (!Objects.equals(order.getCurrentDispatchNo(), dispatchNo)) {
            throw new BusinessConflictException("派发批次已变更，旧批次请求无效，请刷新后重试");
        }
    }

    private void requireCurrentRound(DebugOrder order, Integer roundNo) {
        if (!Objects.equals(order.getCurrentRoundNo(), roundNo)) {
            throw new BusinessConflictException("调试轮次已变更，旧轮次请求无效，请刷新后重试");
        }
    }

    private String joinItems(List<String> items, String emptyMessage) {
        if (null == items) {
            throw new ServiceException(emptyMessage);
        }
        String joined = items.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .collect(Collectors.joining(","));
        if (!StringUtils.hasText(joined)) {
            throw new ServiceException(emptyMessage);
        }
        if (joined.length() > 500) {
            throw new ServiceException("项目内容过长，请精简后再提交");
        }
        return joined;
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
     * 派发结果：分配方式、实际被派人以及本次使用的合法候选集依据。
     */
    private record Assignee(AssignType assignType, UserInfo user, String candidateSnapshot) {
    }
}
