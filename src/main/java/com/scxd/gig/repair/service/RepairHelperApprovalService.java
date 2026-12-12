package com.scxd.gig.repair.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.security.authentication.user.domain.UserDutyChanged;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 跨车间协作邀请失效处理。
 * 人员异动与旧审批撤销在同一事务内完成，定时任务为已有的失效申请补做相同处理。
 * 只结束尚未生效的邀请，不能代替员工拒接，也不能改变主修人员的维修进度。
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class RepairHelperApprovalService {

    private final UserRepository users;
    private final RepairOrderRepository orders;
    private final RepairAssignmentRepository assignments;
    private final RepairExceptionService problems;
    private final AuditService audit;

    /** 调至第三个车间也要重新申请，不允许把原车间的审批权自动带过去。 */
    @EventListener
    public void onDutyChanged(UserDutyChanged event) {
        if (!event.organizationChanged() && users.findById(event.userId())
                .filter(RepairWorkflowAccess::eligibleRepairer).isPresent()) {
            return;
        }
        LocalDateTime now = TimeUtil.now();
        for (String no : assignments.pendingApprovalOrders(event.userId())) {
            RepairOrder order = orders.lockByRepairNo(no).orElse(null);
            if (order == null || order.getStatus().isTerminal()) continue;
            for (RepairAssignment item : assignments.lockPendingApprovals(no, event.userId())) {
                problems.history(order).stream().filter(RepairException::isOpen)
                        .filter(issue -> "HELPER_APPROVAL".equals(issue.getExceptionType()))
                        .filter(issue -> item.getId().equals(issue.getAssignmentId())).findFirst()
                        .ifPresent(issue -> invalidate(order, item, issue, now));
            }
        }
    }

    /** 调用前已锁定主单，旧审批、原待办和独立的重新安排事项一起提交。 */
    public void invalidate(RepairOrder order, RepairAssignment item, RepairException request, LocalDateTime now) {
        if (!request.isOpen() || !"HELPER_APPROVAL".equals(request.getExceptionType())
                || !item.isHelper() || !"WAIT_APPROVAL".equals(item.getStatus())
                || !Objects.equals(request.getAssignmentId(), item.getId())
                || !order.getRepairNo().equals(item.getRepairNo()) || !order.getRepairNo().equals(request.getRepairNo())) {
            return;
        }
        String reason = "协作人员归属或办理资格发生变化，原增援申请已撤销，请重新安排";
        item.end(now, "HELPER_INVALID");
        problems.resolve(request, "HELPER_INVALID", reason, null, now, true);
        RepairException followUp = problems.invalidHelper(order, item, request.getReportedBy(), now);
        order.touch(null, now);
        orders.saveAndFlush(order);
        BizEvent event = audit.recordSystem(AuditCommand.builder()
                .businessType(AuditBusinessType.REPAIR).businessNo(order.getRepairNo())
                .action("HELPER_INVALID").occurredAt(now).reason(reason)
                .previousState(order.getStatus().name()).nextState(order.getStatus().name())
                .targetRecord(item.getId().toString())
                .detail("原增援申请 " + request.getExceptionNo() + "，协作人员编号 " + item.getEmployeeId()
                        + "，重新安排事项 " + followUp.getExceptionNo()).build());
        problems.notifyHandler(followUp, order, event.getOperationNo());
    }
}
