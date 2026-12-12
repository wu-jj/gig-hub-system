package com.scxd.gig.repair.service;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.MessageType;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.service.DeadlineService;
import com.scxd.gig.workflow.service.RosterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 主修与协作的派工批次服务。
 * 所有写入由维修单事务调用。班次、责任人、提醒与待办随同一个批次启停。
 */
@Service
@RequiredArgsConstructor
public class RepairAssignmentService {

    private final RepairAssignmentRepository assignments;
    private final UserRepository users;
    private final RosterService roster;
    private final DeadlineService deadlines;
    private final NotificationService notifications;

    /** 不接受前端传入的角色、车间或姓名；跨车间也只能选择同厂启用的维修员。 */
    List<UserInfo> candidates(RepairOrder order, boolean crossWorkshop) {
        List<Integer> roles = List.of(BizRole.REPAIRER.getRoleId());
        List<UserInfo> candidates = crossWorkshop ? users.findEnabledByRoleIds(roles)
                : users.findEnabledByWorkshopAndRoleIds(order.getWorkshopId(), roles);
        return candidates.stream().filter(RepairWorkflowAccess::eligibleRepairer)
                .filter(user -> order.getFactoryId().equals(user.getFactoryId())).toList();
    }

    UserInfo target(RepairOrder order, Long targetId, boolean helper) {
        return candidates(order, helper).stream().filter(user -> user.getId().equals(targetId))
                .findFirst().orElseThrow(() -> new ServiceException("请选择有效的维修员，主修必须属于本车间"));
    }

    /** 跨车间邀请先锁定人员，再锁主单，与账号异动的加锁顺序一致。 */
    UserInfo lockHelper(Long userId) {
        // 待主单权限校验通过后才反馈候选人是否有效，不能向无权人员泄露账号信息。
        return userId == null ? null : users.lockForAssignment(userId).orElse(null);
    }

    /** 验收退回时原主修可能已经停用、调离或请假，缺排班时仍允许按派工时间计算。 */
    UserInfo availableForRework(RepairOrder order, LocalDateTime now) {
        UserInfo employee = candidates(order, false).stream()
                .filter(user -> user.getId().equals(order.getAssigneeId())).findFirst().orElse(null);
        return employee != null && roster.availableForDispatch(employee.getId(), order.getWorkshopId(), now)
                ? employee : null;
    }

    /** 主单锁保证单内序号唯一。履历不删除，任何批次都不会占用旧批次的编号。 */
    RepairAssignment dispatch(RepairOrder order, UserInfo worker, boolean helper, Long scheduleId, Long operator,
                              LocalDateTime now, boolean continuation) {
        List<RepairAssignment> history = history(order);
        if (history.stream().anyMatch(item -> item.getEndedAt() == null && item.getEmployeeId().equals(worker.getId()))) {
            throw new BusinessConflictException("该人员已在此工单或已有待审批的协作邀请");
        }
        int number = history.isEmpty() ? 1 : history.get(history.size() - 1).getAssignmentNo() + 1;
        boolean approval = helper && !order.getWorkshopId().equals(worker.getWorkshopId());
        Long shiftId = scheduleId(worker, scheduleId, now);
        RepairAssignment item = RepairAssignment.dispatch(order, number, worker.getId(), helper, shiftId, operator,
                now, approval);
        if (continuation) {
            item.continueWork();
        }
        item = assignments.save(item);
        if (!helper) {
            String snapshot = history.isEmpty() && order.getCurrentRoundNo() == 1
                    && worker.getId().equals(order.getAssigneeId()) ? order.getAssigneeSnapshot()
                    : JsonUtil.writeAsString(Map.of("userId", worker.getId(), "name", worker.displayLabel(),
                        "workshopId", worker.getWorkshopId(), "factoryId", worker.getFactoryId()));
            order.assign(item, snapshot);
        }
        if (!approval) {
            deadlines.assigned(item, worker.getWorkshopId(), now);
            if (continuation) {
                deadlines.responded(item.getId());
            }
        }
        return item;
    }

    /** 批准时再次验证人员与班次，不能将旧申请静默转移给代班人。 */
    void approve(RepairAssignment item, UserInfo worker, LocalDateTime now) {
        item.approve(now, scheduleId(worker, item.getScheduleId(), now));
        deadlines.assigned(item, worker.getWorkshopId(), now);
    }

    private Long scheduleId(UserInfo worker, Long scheduleId, LocalDateTime now) {
        EmployeeShiftSchedule shift = roster.shiftFor(worker.getId(), worker.getWorkshopId(), now, scheduleId);
        return shift == null ? null : shift.getId();
    }

    List<RepairAssignment> history(RepairOrder order) {
        return assignments.findByRepairNoOrderByAssignmentNoAsc(order.getRepairNo());
    }

    /** 只认主单指向的主修批次，旧批次、协作人及改派前的离线操作不得写入。 */
    RepairAssignment main(RepairOrder order) {
        return history(order).stream()
                .filter(item -> Objects.equals(item.getId(), order.getCurrentAssignmentId()) && !item.isHelper())
                .filter(item -> Objects.equals(item.getEmployeeId(), order.getAssigneeId()))
                .filter(item -> Objects.equals(item.getRoundNo(), order.getCurrentRoundNo()))
                .findFirst().orElseThrow(() -> new BusinessConflictException("主修已交接或尚未派工，请刷新工单"));
    }

    /** 消息推送本身不代表收到。只在人员实际接单或领导核实后关闭应答提醒。 */
    void responded(RepairAssignment item) {
        deadlines.responded(item.getId());
        notifications.closeTodo(item.getEmployeeId(), TodoType.REPAIR_ACCEPT, item.getRepairNo(), TodoStatus.DONE);
    }

    void end(RepairAssignment item, LocalDateTime now, String reason) {
        item.end(now, reason);
        deadlines.ended(item.getId());
        TodoStatus receipt = "DECLINE".equals(reason) ? TodoStatus.DONE : TodoStatus.INVALID;
        notifications.closeTodo(item.getEmployeeId(), TodoType.REPAIR_ACCEPT, item.getRepairNo(), receipt);
        notifications.closeTodo(item.getEmployeeId(), TodoType.REPAIR_HANDOVER, item.getRepairNo(), TodoStatus.INVALID);
    }

    void dispatchNotice(RepairOrder order, RepairAssignment item, String operationNo) {
        notifications.openTodo(new TodoCommand(item.getEmployeeId(), TodoType.REPAIR_ACCEPT,
                AuditBusinessType.REPAIR, order.getRepairNo()));
        notifications.notify(NotifyCommand.builder().eventNo(operationNo).recipientIds(List.of(item.getEmployeeId()))
                .type(MessageType.REPAIR_DISPATCH).title(item.isHelper() ? "协作邀请待接单" : "维修改派待接单")
                .summary(order.getRepairNo() + " " + order.getObjectName()).bizType(AuditBusinessType.REPAIR)
                .bizNo(order.getRepairNo()).roundNo(order.getCurrentRoundNo()).build());
    }
}
