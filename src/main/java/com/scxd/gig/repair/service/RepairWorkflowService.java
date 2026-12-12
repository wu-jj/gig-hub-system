package com.scxd.gig.repair.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.purchase.service.PurchaseReceiverService;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.command.RepairWorkflowCommand;
import com.scxd.gig.repair.dto.RepairActionResult;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.entity.RepairWaitRecord;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairRoundReasonType;
import com.scxd.gig.repair.enums.RepairWorkflowAction;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.dto.UserAccountDTO;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 维修现场动作和协调处置。
 *
 * <p>每次先预约幂等键，再锁定原工单并核验版本、人员和实时动作权限。
 * 派工批次、异常、提醒、采购领用权和统一事件流水均与主单同事务提交。</p>
 */
@Service
@RequiredArgsConstructor
public class RepairWorkflowService {

    private final RepairOrderRepository orders;
    private final RepairRoundRepository rounds;
    private final RepairWaitRecordRepository waits;
    private final RepairAssignmentRepository assignmentRepository;
    private final RepairAssignmentService assignments;
    private final RepairExceptionService problems;
    private final RepairWorkflowQueryService query;
    private final RepairWorkflowAccess access;
    private final PurchaseReceiverService receivers;
    private final IdempotencyService idempotency;
    private final CurrentOperatorService current;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<UserAccountDTO> candidates(String repairNo, boolean crossWorkshop) {
        RepairOrder order = orders.findByRepairNo(repairNo.trim())
                .orElseThrow(() -> new ServiceException("维修单不存在"));
        OperatorContext operator = current.current();
        if (!access.canCorrect(operator, order)) {
            access.requireManager(operator, order, 100214L);
        } else if (crossWorkshop || !operator.permissionCodes().contains(100214L)) {
            throw new ForbiddenException("结单纠错只能选择原车间的主修候选");
        }
        return assignments.candidates(order, crossWorkshop).stream().map(UserAccountDTO::of).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RepairActionResult action(RepairWorkflowCommand command) {
        OperatorContext operator = current.current();
        RepairWorkflowAction action = RepairWorkflowAction.of(command.action());
        return idempotency.executeReserved(command.requestId().trim(), "REPAIR_FLOW_" + action.name(), operator,
                RepairActionResult.class, () -> execute(command, operator, action));
    }

    private RepairActionResult execute(RepairWorkflowCommand command, OperatorContext operator,
                                       RepairWorkflowAction action) {
        UserInfo helper = action == RepairWorkflowAction.ADD_HELPER ? assignments.lockHelper(command.targetUserId()) : null;
        RepairOrder order = orders.lockByRepairNo(command.repairNo().trim())
                .orElseThrow(() -> new ServiceException("维修单不存在"));
        if (!Objects.equals(command.businessVersion(), order.getBusinessVersion())) {
            throw new BusinessConflictException("维修单已更新，请刷新后再操作");
        }
        var view = query.view(order, operator, false);
        if (!view.actions().contains(action.name())) {
            throw new ForbiddenException("当前人员、办理权限或工单状态不允许此操作");
        }
        boolean selfEnd = action == RepairWorkflowAction.END_HELPER
                && (command.targetUserId() == null || operator.userId().equals(command.targetUserId()));
        boolean leader = switch (action) {
            case DECLINE, START, ASSIST, HANDOVER, ACCEPT_HELPER -> false;
            case END_HELPER -> !selfEnd;
            default -> true;
        };
        if (leader && !StringUtils.hasText(command.reason())) {
            throw new ServiceException("请填写现场核实情况和处理原因");
        }
        if (action == RepairWorkflowAction.END_HELPER && !selfEnd) {
            access.requireManager(operator, order, 100211L);
        }
        LocalDateTime now = TimeUtil.now();
        RepairOrderStatus previous = order.getStatus();
        Long originalEmployee = order.getAssigneeId();
        Long operatorId = operator.userId();
        String reason = command.reason() == null ? null : command.reason().trim();
        RepairAssignment item = null;
        RepairException problem = null;
        boolean sendDispatch = false;
        switch (action) {
            case START -> {
                item = assignments.main(order);
                item.start(now, false);
                order.transition(hasOpenWait(order) ? RepairOrderStatus.PURCHASING : RepairOrderStatus.REPAIRING,
                        null, now);
            }
            case DECLINE, HANDOVER, ASSIST -> {
                item = participant(order, operatorId);
                problem = report(order, item, action.name(), operatorId, reason, now);
            }
            case REASSIGN -> {
                UserInfo target = assignments.target(order, command.targetUserId(), false);
                finishMain(order, action.name(), reason, operatorId, now);
                item = assignments.dispatch(order, target, false, command.scheduleId(), operatorId, now, false);
                order.transition(RepairOrderStatus.WAIT_ACCEPT, null, now);
                receivers.transfer(order, target.getId(), operatorId, now, reason);
                sendDispatch = true;
            }
            case ADD_HELPER -> {
                UserInfo target = helper;
                if (!RepairWorkflowAccess.eligibleRepairer(target) || !order.getFactoryId().equals(target.getFactoryId())) {
                    throw new ServiceException("请选择本厂有现场办理权限的维修员");
                }
                if (Objects.equals(target.getId(), order.getAssigneeId())) {
                    throw new ServiceException("主修不能同时担任本单的协作人");
                }
                item = assignments.dispatch(order, target, true, command.scheduleId(), operatorId, now, false);
                if ("WAIT_APPROVAL".equals(item.getStatus())) {
                    problem = problems.report(item, "HELPER_APPROVAL", operatorId, target.getWorkshopId(), now);
                } else {
                    sendDispatch = true;
                }
            }
            case APPROVE_HELPER, REJECT_HELPER -> {
                boolean allowed = view.exceptions().stream().anyMatch(issue -> issue.canApprove()
                        && issue.exceptionNo().equals(command.exceptionNo()));
                if (!allowed) {
                    throw new ForbiddenException("请指定本人可审批且尚未办理的增援申请");
                }
                RepairException request = problems.history(order).stream()
                        .filter(issue -> issue.getExceptionNo().equals(command.exceptionNo())).findFirst()
                        .orElseThrow(() -> new BusinessConflictException("增援申请不存在"));
                item = assignments.history(order).stream()
                        .filter(row -> row.getId().equals(request.getAssignmentId())).findFirst()
                        .orElseThrow(() -> new BusinessConflictException("协作批次不存在"));
                if (action == RepairWorkflowAction.APPROVE_HELPER) {
                    assignments.approve(item, assignments.target(order, item.getEmployeeId(), true), now);
                    sendDispatch = true;
                } else {
                    assignments.end(item, now, action.name());
                }
                problems.resolve(request, action.name(), reason, operatorId, now, false);
            }
            case ACCEPT_HELPER -> {
                item = participant(order, operatorId);
                item.accept(now);
                item.start(now, false);
                assignments.responded(item);
                problems.resolveFor(order, item.getId(), action.name(), "协作人已确认", operatorId, now, false);
            }
            case END_HELPER -> {
                Long employee = selfEnd ? operatorId : command.targetUserId();
                item = assignments.history(order).stream().filter(row -> row.isHelper() && row.getEndedAt() == null
                                && employee.equals(row.getEmployeeId()))
                        .findFirst().orElseThrow(() -> new BusinessConflictException("该人员没有未结束的协作批次"));
                if (selfEnd && !"ACTIVE".equals(item.getStatus())) {
                    throw new ForbiddenException("本人只能结束已承接的协作");
                }
                assignments.end(item, now, action.name());
                problems.resolveFor(order, item.getId(), action.name(), reason, operatorId, now, true);
            }
            case PROXY_START, RESUME -> item = resume(order, action.name(), operatorId, reason, now);
            case CORRECT -> {
                Long employee = command.targetUserId() == null ? order.getAssigneeId() : command.targetUserId();
                UserInfo target = assignments.target(order, employee, false);
                order.startCorrection(order.getCurrentRoundNo() + 1, RepairOrderStatus.WAIT_ACCEPT);
                order.transition(RepairOrderStatus.WAIT_ACCEPT, null, now);
                item = assignments.dispatch(order, target, false, command.scheduleId(), operatorId, now, false);
                receivers.transfer(order, employee, operatorId, now, reason);
                sendDispatch = true;
            }
            case TAKE_OVER -> {
                // 只在下方登记接管流水，不重置升级时限，也不代替实际的处置结论。
            }
            case RESOLVE_HELPER -> {
                if (view.exceptions().stream().noneMatch(issue -> issue.canResolve()
                        && issue.exceptionNo().equals(command.exceptionNo()))) {
                    throw new ForbiddenException("请指定本人可处理的协作异常");
                }
                RepairException issue = problems.history(order).stream()
                        .filter(row -> row.getExceptionNo().equals(command.exceptionNo())).findFirst()
                        .orElseThrow(() -> new BusinessConflictException("协作异常已处理"));
                item = assignments.history(order).stream()
                        .filter(row -> row.getId().equals(issue.getAssignmentId())).findFirst()
                        .orElseThrow(() -> new BusinessConflictException("协作批次不存在"));
                if (item.isEffective()) {
                    assignments.end(item, now, action.name());
                }
                problems.resolve(issue, action.name(), reason, operatorId, now, false);
            }
        }
        boolean proxy = action == RepairWorkflowAction.PROXY_START || action == RepairWorkflowAction.RESUME;
        order.touch(operatorId, now);
        orders.saveAndFlush(order);
        AuditCommand eventCommand = event(order, action.name(), previous, originalEmployee, item, problem,
                command.requestId(), reason, proxy, now);
        BizEvent event = audit.record(eventCommand);
        if (action == RepairWorkflowAction.CORRECT) {
            rounds.save(RepairRound.of(order.getRepairNo(), order.getCurrentRoundNo(), RepairRoundReasonType.CORRECTION,
                    reason, order.getCurrentRoundNo() - 1, event.getOperationNo()));
        }
        if (problem != null) {
            problems.notifyHandler(problem, order, event.getOperationNo());
        }
        if (sendDispatch) {
            assignments.dispatchNotice(order, item, event.getOperationNo());
        }
        return RepairActionResult.of(order, event.getOperationNo(), now);
    }

    /** 协作仅能回应本人的邀请。执行主修动作时不能借用协作身份。 */
    private RepairAssignment participant(RepairOrder order, Long employee) {
        return assignments.history(order).stream().filter(RepairAssignment::isEffective)
                .filter(item -> employee.equals(item.getEmployeeId())).findFirst()
                .orElseThrow(() -> new BusinessConflictException("原派工批次已经结束，请刷新当前状态"));
    }

    /** 现场上报不要求工人填写分级原因，后续由主任核实。 */
    private RepairException report(RepairOrder order, RepairAssignment item, String type, Long reporter,
                                   String reason, LocalDateTime now) {
        if (!"TIMEOUT".equals(type)) {
            problems.resolveFor(order, item.getId(), type, reason, reporter, now, true);
        }
        if ("DECLINE".equals(type)) {
            item.decline(now);
            assignments.end(item, now, type);
        } else if ("HANDOVER".equals(type)) {
            assignments.end(item, now, type);
        }
        RepairException problem = problems.report(item, type, reporter, order.getWorkshopId(), now);
        if (!item.isHelper()) {
            RepairOrderStatus status = switch (type) {
                case "TIMEOUT" -> RepairOrderStatus.WAIT_ACCEPT;
                case "HANDOVER" -> RepairOrderStatus.WAIT_HANDOVER;
                default -> RepairOrderStatus.WAIT_COORDINATION;
            };
            if ("HANDOVER".equals(type)) {
                order.release();
            }
            if ("HANDOVER".equals(type) || "DECLINE".equals(type)) {
                receivers.transfer(order, null, reporter, now, reason);
            }
            order.transition(status, problem.getHandlerId(), now);
        }
        return problem;
    }

    /** 改派只结束原主修，协作班次和采购原申请人都保留。 */
    private void finishMain(RepairOrder order, String action, String reason, Long operator, LocalDateTime now) {
        List<RepairAssignment> history = assignments.history(order);
        for (RepairAssignment item : history) {
            if (!item.isHelper() && item.getEndedAt() == null) {
                assignments.end(item, now, action);
            }
        }
        problems.resolveMain(order, history, action, reason, operator, now);
    }

    /** 代记开工与恢复保留本人真实回执。拒接后核实仍由原人修理时，另建派工批次。 */
    private RepairAssignment resume(RepairOrder order, String action, Long operator, String reason, LocalDateTime now) {
        UserInfo worker = assignments.target(order, order.getAssigneeId(), false);
        RepairAssignment item = assignments.main(order);
        problems.resolveMain(order, assignments.history(order), action, reason, operator, now);
        if (!item.isEffective()) {
            item = assignments.dispatch(order, worker, false, null, operator, now, true);
            receivers.transfer(order, worker.getId(), operator, now, reason);
        }
        if (item.getStartedAt() == null) {
            item.start(now, true);
        }
        assignments.responded(item);
        // 经领导核实可继续作业时仅结束待料区间，不把未到货物料标记为已领用。
        for (RepairWaitRecord wait : waits.findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(order.getRepairNo())) {
            wait.end(now, operator, reason);
        }
        order.transition(RepairOrderStatus.REPAIRING, null, now);
        return item;
    }

    private boolean hasOpenWait(RepairOrder order) {
        return !waits.findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(order.getRepairNo()).isEmpty();
    }

    /**
     * 定时任务入口。重复到期、已接单和已经改派的旧批次均不再制造异常。
     * 未响应只交由主任核实，不擅自改派。下班时立即释放主修或协作任务。
     */
    @Transactional
    public void timeout(Long assignmentId, boolean shiftEnd, LocalDateTime now) {
        RepairAssignment item = assignmentRepository.findById(assignmentId).orElse(null);
        if (item == null) {
            return;
        }
        RepairOrder order = orders.lockByRepairNo(item.getRepairNo()).orElse(null);
        if (order == null || !item.isEffective() || order.getStatus().isTerminal()
                || order.getStatus() == RepairOrderStatus.WAIT_CONFIRM
                || !Objects.equals(order.getCurrentRoundNo(), item.getRoundNo())
                || (!item.isHelper() && !Objects.equals(item.getId(), order.getCurrentAssignmentId()))) {
            return;
        }
        if (!shiftEnd && (!"PENDING".equals(item.getStatus()) || problems.history(order).stream()
                .anyMatch(issue -> issue.isOpen() && assignmentId.equals(issue.getAssignmentId())))) {
            return;
        }
        RepairOrderStatus previous = order.getStatus();
        Long originalEmployee = order.getAssigneeId();
        String reason = shiftEnd ? "班次已结束或人员调班，系统释放原派工" : "派工超时未收到本人响应";
        RepairException problem;
        if (shiftEnd && item.isHelper()) {
            assignments.end(item, now, "SHIFT_END");
            problems.resolveFor(order, assignmentId, "SHIFT_END", reason, null, now, true);
            problem = null;
        } else {
            problem = report(order, item, shiftEnd ? "HANDOVER" : "TIMEOUT", null, reason, now);
        }
        order.touch(null, now);
        orders.saveAndFlush(order);
        BizEvent event = audit.recordSystem(event(order, shiftEnd ? "SHIFT_END" : "TIMEOUT", previous,
                originalEmployee, item, problem, null, reason, false, now));
        if (problem != null) {
            problems.notifyHandler(problem, order, event.getOperationNo());
        }
    }

    /** 流水保留动作前后主修、批次和异常编号，代记的实际操作人由审计服务读取。 */
    private AuditCommand event(RepairOrder order, String action, RepairOrderStatus previous, Long originalEmployee,
                               RepairAssignment item, RepairException problem, String requestId, String reason,
                               boolean proxy, LocalDateTime now) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("roundNo", order.getCurrentRoundNo());
        detail.put("previousAssigneeId", originalEmployee);
        detail.put("assigneeId", order.getAssigneeId());
        detail.put("handlerId", order.getCurrentHandlerId());
        if (item != null) {
            detail.put("assignmentId", item.getId());
            detail.put("employeeId", item.getEmployeeId());
            detail.put("participantRole", item.getParticipantRole());
            detail.put("scheduleId", item.getScheduleId());
        }
        if (problem != null) {
            detail.put("exceptionNo", problem.getExceptionNo());
        }
        return AuditCommand.builder().businessType(AuditBusinessType.REPAIR).businessNo(order.getRepairNo())
                .action(action).previousState(previous.name()).nextState(order.getStatus().name())
                .requestId(requestId).reason(reason).occurredAt(now).detail(JsonUtil.writeAsString(detail))
                .onBehalfOfId(proxy ? originalEmployee : null).actionSource(proxy ? "PROXY" : null)
                .targetRecord(item == null ? null : String.valueOf(item.getId())).build();
    }
}
