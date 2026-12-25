package com.scxd.gig.workflow.service;

import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.dto.ShiftDTO;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.entity.WorkflowRule;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 维修流程时限登记。与派工、接单、交接和验收在同一事务中增减任务。
 * 每类来源独立取消：派工编号、异常编号及轮次编号取值相同也不会相互误删。
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DeadlineService {
    static final String BEFORE_SHIFT = "BEFORE_SHIFT";
    static final String RECEIPT_REMINDER = "RECEIPT_REMINDER";
    static final String RECEIPT_TIMEOUT = "RECEIPT_TIMEOUT";
    static final String MISSING_SHIFT = "MISSING_SHIFT";
    static final String HANDOVER_REMINDER = "HANDOVER_REMINDER";
    static final String SHIFT_END = "SHIFT_END";
    static final String CONFIRM_TIMEOUT = "CONFIRM_TIMEOUT";
    static final String EXCEPTION_TIMEOUT = "EXCEPTION_TIMEOUT";
    private static final Set<String> RECEIPT = Set.of(BEFORE_SHIFT, RECEIPT_REMINDER, RECEIPT_TIMEOUT);
    private static final Set<String> ASSIGNMENT = Set.of(BEFORE_SHIFT, RECEIPT_REMINDER, RECEIPT_TIMEOUT,
            HANDOVER_REMINDER, SHIFT_END, MISSING_SHIFT);

    private final DeadlineRepository tasks;
    private final ShiftRepository shifts;
    private final WorkflowRuleService rules;
    private final ApplicationEventPublisher events;

    /** 未审批的跨车间增援不能提前发提醒；在岗派出则以派出时间为应答计时起点。 */
    public void assigned(RepairAssignment assignment, Long workshopId, LocalDateTime now) {
        if (!assignment.isEffective()) return;
        EmployeeShiftSchedule shift = assignment.getScheduleId() == null ? null
                : shifts.findById(assignment.getScheduleId()).orElse(null);
        plan(assignment, shift, now, rules.effective(workshopId));
    }

    private void plan(RepairAssignment assignment, EmployeeShiftSchedule shift, LocalDateTime assignedAt,
                      WorkflowRule rule) {
        LocalDateTime base = assignedAt;
        if (shift == null) {
            // 首派时主单尚未入库，等派工流水写完再办理。五分钟后的重查仍由定时任务负责。
            WorkflowDeadline reminder = assignmentTask(assignment, MISSING_SHIFT, assignedAt);
            if (reminder != null) {
                events.publishEvent(new MissingShiftReminder(reminder.getId(), assignment.getRepairNo()));
            }
        } else {
            if (shift.getStartAt().isAfter(assignedAt)) {
                base = shift.getStartAt();
                // 班前提醒时刻及以后派出时，派工通知本身就是首次提醒，不再重复催办。
                LocalDateTime reminder = base.minusMinutes(rule.getBeforeShiftMinutes());
                if (pending(assignment) && assignedAt.isBefore(reminder)) {
                    assignmentTask(assignment, BEFORE_SHIFT, reminder);
                }
            }
            planHandover(assignment, shift, assignedAt, rule);
        }
        if (pending(assignment)) {
            assignmentTask(assignment, RECEIPT_REMINDER, base.plusMinutes(rule.getReceiptReminderMinutes()));
            assignmentTask(assignment, RECEIPT_TIMEOUT, base.plusMinutes(rule.getReceiptTimeoutMinutes()));
        }
    }

    /** 主任代记开工不会补造本人回执，但代记后不再追发接单提醒。 */
    static boolean pending(RepairAssignment assignment) {
        return "PENDING".equals(assignment.getStatus()) && "PENDING".equals(assignment.getReceiptStatus());
    }

    /** 相邻而且明确登记的加班才延长下班时间，不能跨过休息间隔延用下一班。 */
    LocalDateTime endOfDuty(EmployeeShiftSchedule shift) {
        LocalDateTime end = shift.getEndAt();
        if (shift.workerId() == null) return end;
        for (EmployeeShiftSchedule next : shifts.future(shift.workerId(), shift.getWorkshopId(), end)) {
            if (!shift.workerId().equals(next.workerId())) continue;
            if (!"OVERTIME".equals(next.getShiftType()) || !end.equals(next.getStartAt())) break;
            end = next.getEndAt();
        }
        return end;
    }

    void planHandover(RepairAssignment assignment, EmployeeShiftSchedule shift, LocalDateTime now) {
        planHandover(assignment, shift, now, rules.effective(shift.getWorkshopId()));
    }

    private void planHandover(RepairAssignment assignment, EmployeeShiftSchedule shift, LocalDateTime now,
                              WorkflowRule rule) {
        LocalDateTime end = endOfDuty(shift);
        if (now.isBefore(end)) {
            assignmentTask(assignment, HANDOVER_REMINDER, later(later(now, shift.getStartAt()), end.minusMinutes(rule.getHandoverMinutes())));
        }
        assignmentTask(assignment, SHIFT_END, end);
    }

    /** 调班和请假后及时收回原人员任务，不能把已接受的工单直接记到代班人名下。 */
    public void shiftChanged(EmployeeShiftSchedule shift, ShiftDTO before) {
        LocalDateTime now = TimeUtil.now();
        // 仅修改值班主任等信息时不重排已有提醒。只调整班末时间也不影响接单计时。
        boolean sameStart = before != null && before.startAt().equals(shift.getStartAt())
                && before.employeeId().equals(shift.getEmployeeId())
                && before.attendanceStatus().equals(shift.getAttendanceStatus())
                && Objects.equals(before.substituteId(), shift.getSubstituteId());
        if (sameStart && before.endAt().equals(shift.getEndAt()) && before.shiftType().equals(shift.getShiftType())) {
            return;
        }
        for (RepairAssignment assignment : tasks.affected(shift.getId())) {
            if (sameStart && assignment.getEmployeeId().equals(shift.workerId())) {
                cancelAssignment(assignment.getId(), Set.of(HANDOVER_REMINDER, SHIFT_END));
                planHandover(assignment, shift, now);
                continue;
            }
            // 已到期但尚未补扫的接单上报继续执行。若已上报，原异常单独升级，不再给员工重发提醒。
            if (assignment.getEmployeeId().equals(shift.workerId()) && pending(assignment)
                    && receiptExpired(assignment, now)) {
                cancelAssignment(assignment.getId(), Set.of(BEFORE_SHIFT, RECEIPT_REMINDER, HANDOVER_REMINDER, SHIFT_END));
                planHandover(assignment, shift, now);
                continue;
            }
            ended(assignment.getId());
            if (!assignment.getEmployeeId().equals(shift.workerId())
                    || ("ACTIVE".equals(assignment.getStatus()) && shift.getStartAt().isAfter(now))) {
                assignmentTask(assignment, SHIFT_END, now);
            } else {
                plan(assignment, shift, assignment.getAssignedAt(), rules.effective(shift.getWorkshopId()));
            }
        }
        if (shift.workerId() != null && shift.getEndAt().isAfter(now)) {
            bindMissing(shift, now);
        }
        // 新增加班、提前结束、撤销加班、改由他人代班，都需要重算原班次。
        if (before != null && "OVERTIME".equals(before.shiftType())) {
            Long prior = "NORMAL".equals(before.attendanceStatus()) ? before.employeeId() : before.substituteId();
            refreshOvertime(prior, before.workshopId(), before.startAt(), now);
            if (Objects.equals(prior, shift.workerId()) && before.startAt().equals(shift.getStartAt())) return;
        }
        if ("OVERTIME".equals(shift.getShiftType())) {
            refreshOvertime(shift.workerId(), shift.getWorkshopId(), shift.getStartAt(), now);
        }
    }

    /** 已在岗人员只补当前班次。待接单可补下一班，但已超时的工单不能靠补排班重置计时。 */
    private void bindMissing(EmployeeShiftSchedule shift, LocalDateTime now) {
        for (RepairAssignment item : tasks.awaitingRoster(shift.workerId(), shift.getWorkshopId())) {
            boolean inTime = pending(item) && receiptOpen(item, now);
            if (!shift.contains(now) && !inTime) continue;
            item.attachSchedule(shift.getId());
            if (inTime) {
                ended(item.getId());
                plan(item, shift, item.getAssignedAt(), rules.effective(shift.getWorkshopId()));
            } else {
                planHandover(item, shift, now);
            }
        }
    }

    /** 执行催办和补排班均沿用派出时的上报截止时间，不能随新规则提前或推迟。 */
    boolean receiptOpen(RepairAssignment item, LocalDateTime now) {
        return assignmentTasks(item, RECEIPT_TIMEOUT, "PENDING").stream().anyMatch(task -> task.getTriggerAt().isAfter(now));
    }

    /** 调班后立即恢复原员工时，原上报可能仅被撤销。只有真正到期或已执行的批次不再重排接单。 */
    private boolean receiptExpired(RepairAssignment item, LocalDateTime now) {
        return assignmentTasks(item, RECEIPT_TIMEOUT, "PENDING").stream().anyMatch(task -> !task.getTriggerAt().isAfter(now))
                || !assignmentTasks(item, RECEIPT_TIMEOUT, "DONE").isEmpty();
    }

    /** 核对原定下班任务，避免加班后仍按旧班末提醒。 */
    boolean matchesShiftEnd(RepairAssignment item, LocalDateTime end) {
        return assignmentTasks(item, SHIFT_END, "PENDING").stream().anyMatch(task -> end.withNano(0).equals(task.getTriggerAt()));
    }

    private List<WorkflowDeadline> assignmentTasks(RepairAssignment item, String type, String status) {
        return tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", item.getId(), status).stream()
                .filter(task -> type.equals(task.getTaskType()) && item.getRepairNo().equals(task.getBizNo())
                        && item.getEmployeeId().equals(task.getRecipientId())).toList();
    }

    private void refreshOvertime(Long employeeId, Long workshopId, LocalDateTime start, LocalDateTime now) {
        if (employeeId == null) return;
        for (RepairAssignment item : tasks.beforeOvertime(employeeId, workshopId, start)) {
            EmployeeShiftSchedule original = shifts.findById(item.getScheduleId()).orElse(null);
            if (original == null || !employeeId.equals(original.workerId())) continue;
            LocalDateTime end = endOfDuty(original).withNano(0);
            List<WorkflowDeadline> pending = tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", item.getId(), "PENDING");
            if (pending.stream().anyMatch(task -> SHIFT_END.equals(task.getTaskType()) && end.equals(task.getTriggerAt()))) {
                continue;
            }
            pending.stream().filter(task -> SHIFT_END.equals(task.getTaskType())
                            || HANDOVER_REMINDER.equals(task.getTaskType()))
                    .forEach(task -> task.finish(false, now));
            planHandover(item, original, now);
        }
    }

    public void responded(Long assignmentId) {
        cancelAssignment(assignmentId, RECEIPT);
    }

    public void ended(Long assignmentId) {
        cancelAssignment(assignmentId, ASSIGNMENT);
    }

    private void cancelAssignment(Long assignmentId, Set<String> types) {
        tasks.findByBizTypeAndSourceIdAndStatus("REPAIR", assignmentId, "PENDING").stream()
                .filter(task -> types.contains(task.getTaskType())).forEach(task -> task.finish(false, TimeUtil.now()));
    }

    /** 首次验收与后续逐级上报分别配置。跨车间借人由审批方按本车间规则办理。 */
    LocalDateTime nextDeadline(Long workshopId, boolean firstConfirmation, LocalDateTime now) {
        WorkflowRule rule = rules.effective(workshopId);
        return now.plusMinutes(firstConfirmation ? rule.getConfirmationTimeoutMinutes() : rule.getEscalationMinutes());
    }

    /** 以经办人实际收到待办的时间为起点。 */
    public void escalation(String repairNo, Long sourceId, boolean acceptance, Long handlerId, Long workshopId,
                           LocalDateTime now) {
        // 未排到主任时，先保存一条待认领检查任务。派出人仅定位原单，不因此获得办理权限。
        Long reference = handlerId == null ? tasks.dispatcher(repairNo).orElseThrow() : handlerId;
        schedule(repairNo, sourceId, acceptance ? CONFIRM_TIMEOUT : EXCEPTION_TIMEOUT,
                reference, 0, handlerId == null ? now : nextDeadline(workshopId, acceptance, now));
    }

    public void resolved(String repairNo, Long sourceId, boolean acceptance) {
        String type = acceptance ? CONFIRM_TIMEOUT : EXCEPTION_TIMEOUT;
        pendingFor(repairNo).stream().filter(task -> type.equals(task.getTaskType())
                && sourceId.equals(task.getSourceId())).forEach(task -> task.finish(false, TimeUtil.now()));
    }

    public void cancelAll(String repairNo) {
        pendingFor(repairNo).forEach(task -> task.finish(false, TimeUtil.now()));
    }

    private List<WorkflowDeadline> pendingFor(String repairNo) {
        return tasks.findByBizTypeAndBizNoAndStatus("REPAIR", repairNo, "PENDING");
    }

    private WorkflowDeadline assignmentTask(RepairAssignment assignment, String type, LocalDateTime trigger) {
        return schedule(assignment.getRepairNo(), assignment.getId(), type, assignment.getEmployeeId(), 0, trigger);
    }

    /** 仅返回本次新增或恢复的任务。按数据库秒精度判重，已登记的任务不再重复触发。 */
    WorkflowDeadline schedule(String no, Long source, String type, Long recipient, int level, LocalDateTime time) {
        LocalDateTime trigger = time.withNano(0);
        WorkflowDeadline task = tasks.existing(no, source, type, recipient, level, trigger).orElse(null);
        if (task != null && !"CANCELLED".equals(task.getStatus())) return null;
        if (task == null) {
            task = new WorkflowDeadline();
            task.setBizNo(no);
            task.setSourceId(source);
            task.setTaskType(type);
            task.setRecipientId(recipient);
            task.setEscalationLevel(level);
            task.setTriggerAt(trigger);
        }
        task.setStatus("PENDING");
        task.setRetryCount(0);
        task.setExecutedAt(null);
        return tasks.save(task);
    }

    private LocalDateTime later(LocalDateTime first, LocalDateTime second) {
        return first.isAfter(second) ? first : second;
    }
}
