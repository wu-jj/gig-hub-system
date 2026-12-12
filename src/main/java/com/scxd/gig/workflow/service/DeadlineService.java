package com.scxd.gig.workflow.service;

import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.dto.ShiftDTO;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import lombok.RequiredArgsConstructor;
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

    /** 未审批的跨车间增援不能提前发提醒；在岗派出则以派出时间为应答计时起点。 */
    public void assigned(RepairAssignment assignment, LocalDateTime now) {
        if (!assignment.isEffective()) return;
        EmployeeShiftSchedule shift = assignment.getScheduleId() == null ? null
                : shifts.findById(assignment.getScheduleId()).orElse(null);
        plan(assignment, shift, now);
    }

    private void plan(RepairAssignment assignment, EmployeeShiftSchedule shift, LocalDateTime assignedAt) {
        LocalDateTime base = assignedAt;
        if (shift == null) {
            assignmentTask(assignment, MISSING_SHIFT, assignedAt);
        } else {
            if (shift.getStartAt().isAfter(assignedAt)) {
                base = shift.getStartAt();
                // 班前十分钟及以后派出时，派工通知本身就是首次提醒，不再重复催办。
                LocalDateTime reminder = base.minusMinutes(10);
                if (pending(assignment) && assignedAt.isBefore(reminder)) {
                    assignmentTask(assignment, BEFORE_SHIFT, reminder);
                }
            }
            planHandover(assignment, shift, assignedAt);
        }
        if (pending(assignment)) {
            assignmentTask(assignment, RECEIPT_REMINDER, base.plusMinutes(15));
            assignmentTask(assignment, RECEIPT_TIMEOUT, base.plusMinutes(30));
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
        LocalDateTime end = endOfDuty(shift);
        if (now.isBefore(end)) {
            assignmentTask(assignment, HANDOVER_REMINDER, later(now, end.minusMinutes(15)));
        }
        assignmentTask(assignment, SHIFT_END, end);
    }

    /** 调班和请假后及时收回原人员任务，不能把已接受的工单直接记到代班人名下。 */
    public void shiftChanged(EmployeeShiftSchedule shift, ShiftDTO before) {
        LocalDateTime now = TimeUtil.now();
        for (RepairAssignment assignment : tasks.affected(shift.getId())) {
            ended(assignment.getId());
            if (!assignment.getEmployeeId().equals(shift.workerId())
                    || ("ACTIVE".equals(assignment.getStatus()) && shift.getStartAt().isAfter(now))) {
                assignmentTask(assignment, SHIFT_END, now);
            } else {
                plan(assignment, shift, assignment.getAssignedAt());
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
            if (!shift.contains(now) && (!pending(item) || !item.getAssignedAt().plusMinutes(30).isAfter(now))) {
                continue;
            }
            item.attachSchedule(shift.getId());
            if (pending(item) && item.getAssignedAt().plusMinutes(30).isAfter(now)) {
                ended(item.getId());
                plan(item, shift, item.getAssignedAt());
            } else {
                planHandover(item, shift, now);
            }
        }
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

    /** 验收和主任处置分别计时，各级从实际接手时起有半小时处理时间。 */
    public void escalation(String repairNo, Long sourceId, boolean acceptance, Long handlerId, LocalDateTime now) {
        // 未排到主任时，先保存一条待认领检查任务。派出人仅定位原单，不因此获得办理权限。
        Long reference = handlerId == null ? tasks.dispatcher(repairNo).orElseThrow() : handlerId;
        schedule(repairNo, sourceId, acceptance ? CONFIRM_TIMEOUT : EXCEPTION_TIMEOUT,
                reference, 0, handlerId == null ? now : now.plusMinutes(30));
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

    private void assignmentTask(RepairAssignment assignment, String type, LocalDateTime trigger) {
        schedule(assignment.getRepairNo(), assignment.getId(), type, assignment.getEmployeeId(), 0, trigger);
    }

    /** 与 MySQL DATETIME 秒精度保持一致，恢复旧排班时复用已撤销任务，不重复发送已执行的事件。 */
    void schedule(String no, Long source, String type, Long recipient, int level, LocalDateTime time) {
        LocalDateTime trigger = time.withNano(0);
        WorkflowDeadline task = tasks.existing(no, source, type, recipient, level, trigger).orElse(null);
        if (task != null && !"CANCELLED".equals(task.getStatus())) return;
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
        tasks.save(task);
    }

    private LocalDateTime later(LocalDateTime first, LocalDateTime second) {
        return first.isAfter(second) ? first : second;
    }
}
