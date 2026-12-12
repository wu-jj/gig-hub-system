package com.scxd.gig.repair.service;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.MessageType;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.repository.RepairExceptionRepository;
import com.scxd.gig.workflow.service.DeadlineService;
import com.scxd.gig.workflow.service.RosterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 异常与跨车间审批服务。
 * 一份异常对应一条升级计时。相同领导在同一张工单上有多个待处理事项时，
 * 只有该类事项全部办结才关闭合并展示的待办。
 */
@Service
@RequiredArgsConstructor
public class RepairExceptionService {

    private final RepairExceptionRepository exceptions;
    private final RosterService roster;
    private final DeadlineService deadlines;
    private final NotificationService notifications;

    List<RepairException> history(RepairOrder order) {
        return exceptions.findByRepairNoOrderByReportedAtAscIdAsc(order.getRepairNo());
    }

    /** 现场异常找工单当班领导。借人审批找被借调人员所属车间的当班领导。 */
    RepairException report(RepairAssignment item, String type, Long reporter, Long workshopId, LocalDateTime now) {
        Long handler = "HELPER_APPROVAL".equals(type)
                ? roster.approvalLeader(item.getEmployeeId(), workshopId, now, reporter)
                : roster.dutyLeader(item.getEmployeeId(), workshopId, now);
        return open(item, type, reporter, now, handler, workshopId);
    }

    /** 失效的邀请由原申请人重新安排；原申请人已调离或收权时转给本车间值班领导。 */
    RepairException invalidHelper(RepairOrder order, RepairAssignment item, Long applicant, LocalDateTime now) {
        Long handler = applicant == null || roster.needsReplacement(applicant, order.getWorkshopId(), 100211L, now)
                ? roster.dutyLeader(null, order.getWorkshopId(), now) : applicant;
        return open(item, "HELPER_INVALID", null, now, handler, order.getWorkshopId());
    }

    private RepairException open(RepairAssignment item, String type, Long reporter, LocalDateTime now, Long handler,
                                 Long workshopId) {
        RepairException problem = exceptions.save(RepairException.report(UUID.randomUUID().toString().replace("-", ""),
                item, type, reporter, now, handler));
        if (handler != null) {
            notifications.openTodo(new TodoCommand(handler, todoType(problem), AuditBusinessType.REPAIR, item.getRepairNo()));
        }
        deadlines.escalation(item.getRepairNo(), problem.getId(), false, handler, workshopId, now);
        return problem;
    }

    void notifyHandler(RepairException problem, RepairOrder order, String operationNo) {
        if (problem.getHandlerId() == null) {
            return;
        }
        MessageType type = switch (problem.getExceptionType()) {
            case "HELPER_APPROVAL" -> MessageType.REPAIR_HELPER_APPROVAL;
            case "ASSIST" -> MessageType.REPAIR_ASSIST;
            case "HANDOVER" -> MessageType.REPAIR_HANDOVER;
            default -> MessageType.REPAIR_COORDINATE;
        };
        String title = switch (problem.getExceptionType()) {
            case "HELPER_APPROVAL" -> "跨车间协作待审批";
            case "HELPER_INVALID" -> "协作人员已异动，请重新安排";
            case "ASSIST" -> "维修员申请协助";
            case "HANDOVER" -> "维修交接待安排";
            case "DECLINE" -> "维修员已收到，无法承接";
            default -> "派工超时未响应，请核实";
        };
        notifications.notify(NotifyCommand.builder().eventNo(operationNo)
                .recipientIds(List.of(problem.getHandlerId())).type(type).title(title)
                .summary(order.getRepairNo() + " " + order.getObjectName()).bizType(AuditBusinessType.REPAIR)
                .bizNo(order.getRepairNo()).roundNo(order.getCurrentRoundNo()).build());
    }

    /** 仅处理主修的异常，不影响同时存在的协作审批或其他协作人的响应计时。 */
    void resolveMain(RepairOrder order, List<RepairAssignment> history, String action, String reason,
                     Long operator, LocalDateTime now) {
        for (RepairException problem : history(order)) {
            if (problem.isOpen() && history.stream().anyMatch(item -> !item.isHelper()
                    && Objects.equals(item.getId(), problem.getAssignmentId()))) {
                resolve(problem, action, reason, operator, now, false);
            }
        }
    }

    void resolveFor(RepairOrder order, Long assignmentId, String action, String reason, Long operator,
                    LocalDateTime now, boolean cancel) {
        for (RepairException problem : history(order)) {
            if (problem.isOpen() && Objects.equals(assignmentId, problem.getAssignmentId())) {
                resolve(problem, action, reason, operator, now, cancel);
            }
        }
    }

    void resolve(RepairException problem, String action, String reason, Long operator, LocalDateTime now,
                 boolean cancel) {
        // 自动关闭或员工本人后续响应并非领导已核实，不能补造核实记录。
        String verification = cancel || operator == null || "ACCEPT".equals(action) || "ACCEPT_HELPER".equals(action)
                ? null : reason;
        problem.resolve(action, verification, reason, operator, now, cancel);
        deadlines.resolved(problem.getRepairNo(), problem.getId(), false);
        if (problem.getHandlerId() == null) {
            return;
        }
        TodoType type = todoType(problem);
        boolean remaining = exceptions.findByRepairNoOrderByReportedAtAscIdAsc(problem.getRepairNo()).stream()
                .anyMatch(item -> item.isOpen() && type == todoType(item)
                        && Objects.equals(problem.getHandlerId(), item.getHandlerId()));
        if (!remaining) {
            notifications.closeTodo(problem.getHandlerId(), type, problem.getRepairNo(),
                    cancel ? TodoStatus.INVALID : TodoStatus.DONE);
        }
    }

    private TodoType todoType(RepairException problem) {
        return "HELPER_APPROVAL".equals(problem.getExceptionType())
                ? TodoType.REPAIR_HELPER_APPROVAL : TodoType.REPAIR_COORDINATE;
    }
}
