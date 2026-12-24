package com.scxd.gig.repair.access;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.workflow.service.RosterService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 维修单数据范围与办理权限。
 *
 * <p>列表和详情使用相同的数据范围。跨车间仅允许访问审批中的指定协作单或本人正在
 * 参与的协作单。每次提交在主单锁内按账号的实时授权再次计算，不信任客户端按钮。</p>
 */
@Component
@RequiredArgsConstructor
public class RepairWorkflowAccess {

    private final RosterService rosterService;

    /** 只扩大对指定工单的可见范围，不把协作人所在车间授权给整个申请车间。 */
    public Specification<RepairOrder> readable(OperatorContext operator) {
        if (operator.isAdmin()) {
            return (root, query, builder) -> builder.conjunction();
        }
        Set<Long> managed = rosterService.managedWorkshops(operator);
        Set<Long> workshops = new HashSet<>(managed);
        if (operator.has(BizRole.REPAIR_SUPERVISOR) && operator.workshopId() != null) {
            workshops.add(operator.workshopId());
        }
        return (root, query, builder) -> {
            List<Predicate> any = new ArrayList<>();
            if (!workshops.isEmpty()) {
                any.add(root.get("workshopId").in(workshops));
            }
            if (operator.has(BizRole.REPAIRER) && operator.workshopId() != null) {
                any.add(builder.and(builder.equal(root.get("workshopId"), operator.workshopId()),
                        builder.equal(root.get("assigneeId"), operator.userId())));
                var participation = query.subquery(Long.class);
                var assignment = participation.from(RepairAssignment.class);
                participation.select(assignment.get("id")).where(
                        builder.equal(assignment.get("repairNo"), root.get("repairNo")),
                        builder.equal(assignment.get("employeeId"), operator.userId()),
                        builder.equal(assignment.get("participantRole"), "HELPER"),
                        assignment.get("status").in("PENDING", "ACTIVE"));
                any.add(builder.and(builder.equal(root.get("factoryId"), operator.factoryId()),
                        builder.exists(participation)));
            }
            if (!managed.isEmpty() && operator.permissionCodes().contains(100212L)) {
                var approval = query.subquery(Long.class);
                var request = approval.from(RepairAssignment.class);
                var employee = approval.from(UserInfo.class);
                var issue = approval.from(RepairException.class);
                approval.select(request.get("id")).where(
                        builder.equal(request.get("repairNo"), root.get("repairNo")),
                        builder.equal(request.get("status"), "WAIT_APPROVAL"),
                        builder.equal(issue.get("assignmentId"), request.get("id")),
                        builder.equal(issue.get("status"), "OPEN"),
                        builder.equal(issue.get("exceptionType"), "HELPER_APPROVAL"),
                        builder.equal(issue.get("handlerId"), operator.userId()),
                        builder.equal(employee.get("id"), request.get("employeeId")),
                        builder.equal(employee.get("factoryId"), root.get("factoryId")),
                        employee.get("workshopId").in(managed));
                any.add(builder.exists(approval));
            }
            return builder.or(any.toArray(Predicate[]::new));
        };
    }

    /** 判断是否为本单所属车间有权办理的领导，纯管理后台账号没有现场办理权。 */
    public void requireManager(OperatorContext operator, RepairOrder order, long permission) {
        if (!operator.permissionCodes().contains(permission) || !canHandle(operator, order)) {
            throw new ForbiddenException("当前账号无权办理该车间维修单");
        }
    }

    /** 误验收纠错须由对本车间有管理权的上级进行，独立于已结束的验收待办。 */
    public boolean canCorrect(OperatorContext operator, RepairOrder order) {
        return order.getStatus() == RepairOrderStatus.SUCCESS && !operator.isAdmin()
                && operator.permissionCodes().contains(100215L)
                && operator.hasAny(BizRole.PRODUCTION_MANAGER, BizRole.FACTORY_DIRECTOR)
                && rosterService.manages(operator, order.getWorkshopId());
    }

    /** 协作拒接、超时和人员异动的经办权独立于主修的协调权。 */
    public boolean canResolveHelper(OperatorContext operator, RepairOrder order, RepairException problem,
                                    RepairAssignment assignment) {
        return !operator.isAdmin() && operator.permissionCodes().contains(100211L)
                && !order.getStatus().isTerminal() && problem.isOpen()
                && assignment != null && assignment.isHelper()
                && Objects.equals(problem.getAssignmentId(), assignment.getId())
                && Set.of("DECLINE", "TIMEOUT", "HELPER_INVALID").contains(problem.getExceptionType())
                && (problem.getHandlerId() == null ? operator.has(BizRole.WORKSHOP_DIRECTOR)
                        && Objects.equals(operator.workshopId(), order.getWorkshopId())
                        : operator.userId().equals(problem.getHandlerId()))
                && rosterService.manages(operator, order.getWorkshopId());
    }

    /** 主任负责本车间日常办理；上级只有接到转交才有处置权，升级后原经办人不能抢先结案。 */
    private boolean canHandle(OperatorContext operator, RepairOrder order) {
        if (operator.isAdmin() || !rosterService.manages(operator, order.getWorkshopId())) {
            return false;
        }
        if (order.getCurrentHandlerId() != null) {
            return operator.userId().equals(order.getCurrentHandlerId());
        }
        return operator.has(BizRole.WORKSHOP_DIRECTOR)
                && Objects.equals(operator.workshopId(), order.getWorkshopId());
    }

    /** 跨车间的派出方不能自行批准本次增援，必须由人员所属车间的有权领导核实。 */
    public boolean canApprove(OperatorContext operator, RepairOrder order, RepairException problem,
                              RepairAssignment assignment, UserInfo employee) {
        return !operator.isAdmin() && operator.permissionCodes().contains(100212L)
                && !order.getStatus().isTerminal() && problem.isOpen()
                && "HELPER_APPROVAL".equals(problem.getExceptionType())
                && !operator.userId().equals(problem.getReportedBy())
                && operator.userId().equals(problem.getHandlerId())
                && assignment != null && assignment.isHelper() && "WAIT_APPROVAL".equals(assignment.getStatus())
                && Objects.equals(problem.getAssignmentId(), assignment.getId())
                && eligibleRepairer(employee) && Objects.equals(employee.getFactoryId(), order.getFactoryId())
                && !Objects.equals(employee.getWorkshopId(), order.getWorkshopId())
                && rosterService.manages(operator, employee.getWorkshopId());
    }

    /** 邀请生成后人员可能已停用或被撤去现场办理权，审批与自动清理使用相同资格。 */
    public static boolean eligibleRepairer(UserInfo employee) {
        return employee != null && employee.isEnabled() && employee.getWorkshopId() != null
                && employee.getRoles() != null && employee.getRoles().stream()
                    .anyMatch(role -> Objects.equals(role.getRoleId(), BizRole.REPAIRER.getRoleId()))
                && employee.getRoles().stream().noneMatch(role -> Objects.equals(role.getRoleId(), BizRole.ADMIN.getRoleId()))
                && employee.getAuthorityCodes(employee.getRoles()).contains(100210L);
    }

    /** 主修动作取主单状态，协作动作只取自己的批次，两个状态不能互相覆盖。 */
    public List<String> actions(OperatorContext operator, RepairOrder order, List<RepairAssignment> assignments,
                                boolean canApprove, boolean canResolve, boolean readyForConfirmation) {
        if (operator.isAdmin()) {
            return List.of();
        }
        Set<String> actions = new LinkedHashSet<>();
        boolean superior = operator.hasAny(BizRole.PRODUCTION_MANAGER, BizRole.FACTORY_DIRECTOR);
        Set<Long> codes = operator.permissionCodes();
        RepairOrderStatus status = order.getStatus();
        if (status.isTerminal()) {
            return canCorrect(operator, order) ? List.of("CORRECT") : List.of();
        }
        if (operator.has(BizRole.REPAIRER) && operator.workshopId() != null) {
            if (Objects.equals(order.getWorkshopId(), operator.workshopId())
                    && Objects.equals(order.getAssigneeId(), operator.userId())
                    && assignments.stream().anyMatch(item -> !item.isHelper() && item.isEffective()
                        && Objects.equals(item.getId(), order.getCurrentAssignmentId())
                        && Objects.equals(item.getEmployeeId(), operator.userId()))) {
                ownActions(actions, status, codes, readyForConfirmation);
            }
            if (codes.contains(100210L) && order.getFactoryId().equals(operator.factoryId())) {
                assignments.stream().filter(RepairAssignment::isHelper).filter(RepairAssignment::isEffective)
                        .filter(item -> operator.userId().equals(item.getEmployeeId()))
                        .forEach(item -> {
                            if ("PENDING".equals(item.getStatus())) {
                                actions.add("ACCEPT_HELPER");
                                actions.add("DECLINE");
                            } else {
                                actions.add("END_HELPER");
                            }
                        });
            }
        }
        if (canResolve && codes.contains(100211L)) {
            actions.add("RESOLVE_HELPER");
        }
        if (canApprove && codes.contains(100212L)) {
            actions.add("APPROVE_HELPER");
            actions.add("REJECT_HELPER");
        }
        if (canHandle(operator, order)) {
            if (codes.contains(100205L)) {
                actions.add("VOID");
            }
            if (codes.contains(100213L) && superior && order.getCurrentHandlerId() != null
                    && order.getEscalationLevel() > 0) {
                actions.add("TAKE_OVER");
            }
            if (status == RepairOrderStatus.WAIT_CONFIRM) {
                if (codes.contains(100204L)) {
                    actions.add("CONFIRM");
                }
            } else if (codes.contains(100211L)) {
                actions.add("REASSIGN");
                actions.add("ADD_HELPER");
                if (assignments.stream().anyMatch(item -> item.isHelper() && item.getEndedAt() == null)) {
                    actions.add("END_HELPER");
                }
                if (order.getAssigneeId() != null) {
                    if (status == RepairOrderStatus.WAIT_ACCEPT || status == RepairOrderStatus.ACCEPTED
                            || status == RepairOrderStatus.REWORKING) {
                        actions.add("PROXY_START");
                    } else if (status == RepairOrderStatus.WAIT_COORDINATION || status == RepairOrderStatus.PURCHASING) {
                        actions.add("RESUME");
                    }
                }
            }
        }
        return List.copyOf(actions);
    }

    /** 仅在有作废权限的单据详情检查全部采购，不能依据当前人可见的采购摘要推断。 */
    public DetailActions detailActions(RepairOrder order, List<String> actions, RepairPurchaseGuard guard) {
        if (!actions.contains("VOID") || guard == null || !guard.hasOpenPurchase(order.getRepairNo())) {
            return new DetailActions(actions, false);
        }
        return new DetailActions(actions.stream().filter(action -> !"VOID".equals(action)).toList(), true);
    }

    public record DetailActions(List<String> availableActions, boolean voidBlockedByPurchase) {
    }

    private void ownActions(Set<String> actions, RepairOrderStatus status, Set<Long> codes, boolean ready) {
        if (status == RepairOrderStatus.WAIT_ACCEPT && codes.contains(100202L)) {
            actions.add("ACCEPT");
        }
        if (status == RepairOrderStatus.REPAIRING && ready && codes.contains(100203L)) {
            actions.add("REQUEST_CONFIRM");
        }
        if (!codes.contains(100210L)) {
            return;
        }
        switch (status) {
            case WAIT_ACCEPT -> actions.add("DECLINE");
            // 接单回执已生效，无法继续时只能交接，不能再以拒接结束同一派次。
            case ACCEPTED, REWORKING -> actions.addAll(List.of("START", "HANDOVER"));
            case REPAIRING, PURCHASING -> actions.addAll(List.of("ASSIST", "HANDOVER"));
            case WAIT_COORDINATION -> actions.add("HANDOVER");
            default -> { /* 交接或验收中的单据等待领导处理。 */ }
        }
    }
}
