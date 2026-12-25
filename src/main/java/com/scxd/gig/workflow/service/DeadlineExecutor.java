package com.scxd.gig.workflow.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.MessageType;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairExceptionRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.service.RepairWorkflowService;
import com.scxd.gig.repair.service.RepairHelperApprovalService;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.entity.WorkflowDeadline.Outcome;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import static com.scxd.gig.workflow.entity.WorkflowDeadline.Outcome.*;
import static com.scxd.gig.workflow.service.DeadlineService.*;

/**
 * 单条时限任务的事务入口。
 * 同人工操作一致，先锁主单、再核对批次与责任人。两台服务同时扫描，只有第一台可写入事件。
 */
@Service
@RequiredArgsConstructor
public class DeadlineExecutor {

    private final DeadlineRepository tasks;
    private final DeadlineService deadlines;
    private final ShiftRepository shifts;
    private final RosterService roster;
    private final RepairOrderRepository orders;
    private final RepairAssignmentRepository assignments;
    private final RepairExceptionRepository exceptions;
    private final UserRepository users;
    private final RepairWorkflowService workflow;
    private final RepairHelperApprovalService approvals;
    private final AuditService audit;
    private final NotificationService notifications;

    /**
     * 派工提交后立即核对缺班，不依赖定时扫描。首派登记任务时主单还未入库，
     * 故等派工成功后再独立办理。提醒失败只回滚本次提醒，保留原派工和待重试任务。
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void remindMissingShift(MissingShiftReminder reminder) {
        execute(reminder.taskId(), reminder.repairNo(), TimeUtil::now);
    }

    /** 业务动作、事件、站内消息、待办和执行标记同事务提交，异常时全部回滚。 */
    @Transactional
    public void execute(Long id, String no, Supplier<LocalDateTime> clock) {
        RepairOrder order = orders.lockByRepairNo(no).orElse(null);
        WorkflowDeadline task = tasks.lockTask(id).orElse(null);
        // 排队等锁期间，临时授权或班次可能已经结束。办理和下一级计时共用取锁后的时点。
        LocalDateTime now = clock.get();
        if (task == null || !"REPAIR".equals(task.getBizType()) || !no.equals(task.getBizNo()) || !"PENDING".equals(task.getStatus())
                || task.getTriggerAt().isAfter(now)) {
            return;
        }
        Outcome outcome = order == null || order.getStatus().isTerminal() ? CANCELLED : switch (task.getTaskType()) {
            case CONFIRM_TIMEOUT -> confirm(order, task, now);
            case EXCEPTION_TIMEOUT -> exception(order, task, now);
            default -> assignment(order, task, now);
        };
        task.finish(outcome, now);
    }

    /** 失败计数在原事务回滚后单独提交，待下轮继续执行。 */
    @Transactional
    public void failed(Long id) {
        tasks.lockTask(id).filter(task -> "PENDING".equals(task.getStatus()))
                .ifPresent(task -> task.setRetryCount(task.getRetryCount() + 1));
    }

    private Outcome assignment(RepairOrder order, WorkflowDeadline task, LocalDateTime now) {
        RepairAssignment item = assignments.findById(task.getSourceId()).orElse(null);
        if (item == null || !item.isEffective() || !order.getRepairNo().equals(item.getRepairNo())
                || !task.getRecipientId().equals(item.getEmployeeId())
                || (!item.isHelper() && !item.getId().equals(order.getCurrentAssignmentId()))) {
            return CANCELLED;
        }
        EmployeeShiftSchedule shift = item.getScheduleId() == null ? null
                : shifts.findById(item.getScheduleId()).orElse(null);
        if (MISSING_SHIFT.equals(task.getTaskType())) {
            return shift == null ? missingShift(order, item, task, now) : CANCELLED;
        }
        if (HANDOVER_REMINDER.equals(task.getTaskType()) || SHIFT_END.equals(task.getTaskType())) {
            return handover(order, item, task, shift, now) ? DONE : CANCELLED;
        }
        return receipt(order, item, task, shift, now) ? DONE : CANCELLED;
    }

    /** 同一派工只提醒一次。员工接单并不补齐排班，改派、结束或补班后不再追发。 */
    private Outcome missingShift(RepairOrder order, RepairAssignment item, WorkflowDeadline task, LocalDateTime now) {
        String no = order.getRepairNo();
        String assignment = item.getId().toString();
        if (item.getEndedAt() != null || !Objects.equals(item.getRoundNo(), order.getCurrentRoundNo())
                || tasks.hasShiftReminder(no, assignment)) {
            return CANCELLED;
        }
        Long leader = roster.dutyLeader(item.getEmployeeId(), order.getWorkshopId(), now);
        if (leader == null) {
            deadlines.schedule(no, item.getId(), MISSING_SHIFT, item.getEmployeeId(), 0, now.plusMinutes(5));
            return RECHECKED;
        }
        // 借调人员由所属车间维护排班，原单只提醒有权协调的负责人。
        String action = item.isHelper() ? "请协调协作人员所属车间补录排班" : "请补录排班";
        String summary = "第 " + item.getRoundNo() + " 轮第 " + item.getAssignmentNo()
                + " 次派工缺少班次，" + action + "。应答时限按派出时间计算，无法自动判定下班时间";
        send(order, task, leader, MessageType.REPAIR_COORDINATE, "派工缺少班次，请核对排班", summary, now);
        // 消息服务可能跳过重复通知。只有消息与原单流水确实关联，才允许提交提醒结果。
        if (!tasks.hasShiftReminder(no, assignment)) {
            throw new ServiceException("补录排班提醒未写入站内消息，请重试");
        }
        return DONE;
    }

    private boolean receipt(RepairOrder order, RepairAssignment item, WorkflowDeadline task,
                            EmployeeShiftSchedule shift, LocalDateTime now) {
        if (!pending(item)) return false;
        if (shift != null && (!item.getEmployeeId().equals(shift.workerId())
                || !now.isBefore(deadlines.endOfDuty(shift)))) return false;
        if (RECEIPT_TIMEOUT.equals(task.getTaskType())) {
            workflow.timeout(item.getId(), false, now);
            return true;
        }
        // 服务重启补扫时，不把已经过时的两次催办和超时升级连续发给员工。
        LocalDateTime base = shift != null && shift.getStartAt().isAfter(item.getAssignedAt())
                ? shift.getStartAt() : item.getAssignedAt();
        boolean beforeShift = BEFORE_SHIFT.equals(task.getTaskType());
        if (!beforeShift && !RECEIPT_REMINDER.equals(task.getTaskType())) return false;
        // 旧版把错过的班前提醒改到派单当时。补扫这类存量任务时同样不补发，开班后只保留正式催办。
        if (beforeShift) {
            if (shift == null || !item.getAssignedAt().isBefore(task.getTriggerAt())
                    || !task.getTriggerAt().isBefore(base) || !now.isBefore(base)) return false;
        } else if (!task.getTriggerAt().isAfter(base) || !deadlines.receiptOpen(item, now)) {
            return false;
        }
        if (!canNotifyWorker(order, item, shift)) return false;
        send(order, task, item.getEmployeeId(), MessageType.REPAIR_RECEIPT_REMINDER,
                beforeShift ? "上班前请确认维修派工" : "维修派工仍未回应",
                "请确认接单，或选择已收到、无法承接", now);
        return true;
    }

    private boolean canNotifyWorker(RepairOrder order, RepairAssignment item, EmployeeShiftSchedule shift) {
        UserInfo worker = users.findById(item.getEmployeeId()).orElse(null);
        return RepairWorkflowAccess.eligibleRepairer(worker)
                && order.getFactoryId().equals(worker.getFactoryId())
                && (item.isHelper() || order.getWorkshopId().equals(worker.getWorkshopId()))
                && (shift == null || shift.getWorkshopId().equals(worker.getWorkshopId()));
    }

    /** 下班前重读加班记录；临时请假或换人后，原员工也须及时释放。 */
    private boolean handover(RepairOrder order, RepairAssignment item, WorkflowDeadline task,
                             EmployeeShiftSchedule shift, LocalDateTime now) {
        if (shift == null) return false;
        boolean replaced = !item.getEmployeeId().equals(shift.workerId()) || shift.getStartAt().isAfter(now);
        LocalDateTime end = deadlines.endOfDuty(shift);
        if (SHIFT_END.equals(task.getTaskType())) {
            if (!replaced && end.isAfter(now)) {
                deadlines.planHandover(item, shift, now);
                return false;
            }
            workflow.timeout(item.getId(), true, now);
            return true;
        }
        if (replaced || !now.isBefore(end) || !deadlines.matchesShiftEnd(item, end)
                || !canNotifyWorker(order, item, shift)) return false;
        send(order, task, item.getEmployeeId(), MessageType.REPAIR_HANDOVER,
                "临近下班，请确认交接", "尚未完成的维修请及时发起交接", now);
        return true;
    }

    private Outcome confirm(RepairOrder order, WorkflowDeadline task, LocalDateTime now) {
        if (order.getStatus() != RepairOrderStatus.WAIT_CONFIRM
                || task.getSourceId() != order.getCurrentRoundNo().longValue()) return CANCELLED;
        return transfer(order, task, null, order.getWorkshopId(), true, now);
    }

    private Outcome exception(RepairOrder order, WorkflowDeadline task, LocalDateTime now) {
        RepairException problem = exceptions.findById(task.getSourceId()).orElse(null);
        if (problem == null || !problem.isOpen() || !order.getRepairNo().equals(problem.getRepairNo())) return CANCELLED;
        RepairAssignment item = assignments.findById(problem.getAssignmentId()).orElse(null);
        if (item == null || !order.getRepairNo().equals(item.getRepairNo())) return CANCELLED;
        Long workshopId = order.getWorkshopId();
        if ("HELPER_APPROVAL".equals(problem.getExceptionType())) {
            if (!item.isHelper() || !"WAIT_APPROVAL".equals(item.getStatus())
                    || problem.getHandlerId() != null && !task.getRecipientId().equals(problem.getHandlerId())) return CANCELLED;
            workshopId = users.findById(item.getEmployeeId()).filter(RepairWorkflowAccess::eligibleRepairer)
                    .filter(user -> order.getFactoryId().equals(user.getFactoryId()))
                    .map(UserInfo::getWorkshopId).orElse(null);
            if (workshopId == null || workshopId.equals(order.getWorkshopId())) {
                approvals.invalidate(order, item, problem, now);
                return DONE;
            }
        }
        return transfer(order, task, problem, workshopId, !item.isHelper(), now);
    }

    /** 只转交当前事项；协作拒接和借人审批不得抢占主单负责人。 */
    private Outcome transfer(RepairOrder order, WorkflowDeadline task, RepairException problem,
                             Long workshopId, boolean main, LocalDateTime now) {
        Long previous = problem == null ? order.getCurrentHandlerId() : problem.getHandlerId();
        if (previous != null && !task.getRecipientId().equals(previous)) return CANCELLED;
        boolean approval = problem != null && "HELPER_APPROVAL".equals(problem.getExceptionType());
        TodoType type = problem == null ? TodoType.REPAIR_CONFIRM
                : approval ? TodoType.REPAIR_HELPER_APPROVAL : TodoType.REPAIR_COORDINATE;
        long permission = problem == null ? HandlerSelection.CONFIRM
                : approval ? HandlerSelection.APPROVE : HandlerSelection.COORDINATE;
        HandlerSelection selection = new HandlerSelection(permission, approval ? problem.getReportedBy() : null);
        boolean unavailable = previous != null && ((approval && previous.equals(problem.getReportedBy()))
                || roster.needsReplacement(previous, workshopId, permission, now));
        Long next = previous == null ? roster.dutyLeader(null, workshopId, now, selection)
                : roster.superior(previous, workshopId, now, selection);
        if (next == null && unavailable) next = roster.dutyLeader(null, workshopId, now, selection);
        if (next == null || next.equals(previous) || (approval && next.equals(problem.getReportedBy()))
                || roster.needsReplacement(next, workshopId, permission, now)) {
            // 顶层保留原待办；无有效经办人时持续重查，不能因一次排班缺失就永久搁置。
            if (previous == null || unavailable) {
                if (unavailable) {
                    // 原经办人已经失权时撤回旧待办。后续复查按无负责人处理，原编号仅用于定位计时任务。
                    if (problem != null) problem.escalate(null);
                    if (main && previous.equals(order.getCurrentHandlerId())) order.clearHandler();
                    if (problem == null || !stillPending(order.getRepairNo(), previous, approval)) {
                        notifications.closeTodo(previous, type, order.getRepairNo(), TodoStatus.INVALID);
                    }
                    audit.recordSystem(AuditCommand.builder().businessType(AuditBusinessType.REPAIR)
                            .businessNo(order.getRepairNo()).action(task.getTaskType()).occurredAt(now)
                            .targetRecord(task.getSourceId().toString()).reason(selection.auditReason())
                            .detail("原经办人已无法办理，撤回待办，等待重新分配").build());
                }
                deadlines.schedule(task.getBizNo(), task.getSourceId(), task.getTaskType(),
                        task.getRecipientId(), task.getEscalationLevel(), now.plusMinutes(5));
                return RECHECKED;
            } else {
                if (!tasks.existsByBizTypeAndBizNoAndSourceIdAndTaskTypeAndRecipientIdAndEscalationLevelAndStatus(
                        task.getBizType(), task.getBizNo(), task.getSourceId(), task.getTaskType(), previous,
                        task.getEscalationLevel(), "DONE")) {
                    send(order, task, previous, MessageType.REPAIR_ESCALATE, "处理已超时，仍待本人办理",
                            "未找到可继续转交的上级，请及时线下核实", now, selection.auditReason());
                }
                deadlines.schedule(task.getBizNo(), task.getSourceId(), task.getTaskType(),
                        previous, task.getEscalationLevel(), deadlines.nextDeadline(workshopId, false, now));
            }
            return DONE;
        }
        if (problem != null) problem.escalate(next);
        if (main && Objects.equals(order.getCurrentHandlerId(), previous)) order.escalate(next);
        String no = order.getRepairNo();
        if (previous != null && (problem == null || !stillPending(no, previous, approval))) {
            notifications.closeTodo(previous, type, no, TodoStatus.INVALID);
        }
        notifications.openTodo(new TodoCommand(next, type, AuditBusinessType.REPAIR, no));
        send(order, task, next, MessageType.REPAIR_ESCALATE, problem == null ? "维修验收待处理" : "维修异常待处理",
                previous == null ? "已找到当班经办人，转交处理" : "原负责人 " + previous + " 超过办理时限，已转交上级",
                now, selection.auditReason());
        deadlines.schedule(no, task.getSourceId(), task.getTaskType(), next,
                task.getEscalationLevel() + (previous == null ? 0 : 1),
                deadlines.nextDeadline(workshopId, problem == null && previous == null
                        && task.getEscalationLevel() == 0, now));
        // 占位编号可能恰好是新经办人本人。补齐负责人不能占用该人本级首次超时提醒。
        return previous == null ? RECHECKED : DONE;
    }

    private boolean stillPending(String no, Long previous, boolean approval) {
        return exceptions.findByRepairNoOrderByReportedAtAscIdAsc(no).stream()
                .anyMatch(item -> item.isOpen() && previous.equals(item.getHandlerId())
                        && approval == "HELPER_APPROVAL".equals(item.getExceptionType()));
    }

    private void send(RepairOrder order, WorkflowDeadline task, Long recipient, MessageType type,
                      String title, String summary, LocalDateTime now) {
        send(order, task, recipient, type, title, summary, now, null);
    }

    private void send(RepairOrder order, WorkflowDeadline task, Long recipient, MessageType type,
                      String title, String summary, LocalDateTime now, String reason) {
        BizEvent event = audit.recordSystem(AuditCommand.builder().businessType(AuditBusinessType.REPAIR)
                .businessNo(order.getRepairNo()).action(task.getTaskType()).occurredAt(now).reason(reason)
                .targetRecord(task.getSourceId().toString())
                .detail(title + "，" + summary + "，接收人编号 " + recipient).build());
        notifications.notify(NotifyCommand.builder().eventNo(event.getOperationNo()).recipientIds(List.of(recipient))
                .type(type).title(title).summary(order.getRepairNo() + " " + summary)
                .bizType(AuditBusinessType.REPAIR).bizNo(order.getRepairNo()).roundNo(order.getCurrentRoundNo()).build());
    }
}
