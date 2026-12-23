package com.scxd.gig.repair.service;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.repository.BizEventRepository;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.dto.RepairAssignmentDTO;
import com.scxd.gig.repair.dto.RepairExceptionDTO;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.repository.ShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 统一组装当前人的处理入口与派工历史，避免移动端按角色自行推断写权限。 */
@Service
@RequiredArgsConstructor
public class RepairWorkflowQueryService {

    private final BizEventRepository events;
    private final RepairAssignmentService assignments;
    private final RepairExceptionService exceptions;
    private final RepairWorkflowAccess access;
    private final UserRepository users;
    private final ShiftRepository shifts;

    /** 写动作只需现有权限快照，不额外读取历史排班。 */
    WorkflowView view(RepairOrder order, OperatorContext operator, boolean ready) {
        return assemble(order, operator, ready, false);
    }

    WorkflowView detailView(RepairOrder order, OperatorContext operator, boolean ready) {
        return assemble(order, operator, ready, true);
    }

    /** 批量读取称呼，审批权逐条计算。同一单可以同时请不同车间增援。 */
    private WorkflowView assemble(RepairOrder order, OperatorContext operator, boolean ready, boolean includeShifts) {
        List<RepairAssignment> history = assignments.history(order);
        Map<Long, RepairAssignment> byId = history.stream()
                .collect(Collectors.toMap(RepairAssignment::getId, Function.identity()));
        Set<Long> ids = new HashSet<>();
        history.forEach(item -> ids.add(item.getEmployeeId()));
        if (order.getCurrentHandlerId() != null) {
            ids.add(order.getCurrentHandlerId());
        }
        Map<Long, UserInfo> people = users.findAllById(ids).stream()
                .collect(Collectors.toMap(UserInfo::getId, Function.identity()));
        List<RepairExceptionDTO> issues = exceptions.history(order).stream()
                .map(item -> problem(operator, order, item, byId.get(item.getAssignmentId()), people)).toList();
        Map<Long, EmployeeShiftSchedule> schedules = includeShifts ? schedules(history) : Map.of();
        List<RepairAssignmentDTO> records = history.stream().map(item ->
                RepairAssignmentDTO.of(item, name(people.get(item.getEmployeeId())),
                        item.getScheduleId() == null ? null : schedules.get(item.getScheduleId()))).toList();
        List<String> actions = access.actions(operator, order, history,
                issues.stream().anyMatch(RepairExceptionDTO::canApprove),
                issues.stream().anyMatch(RepairExceptionDTO::canResolve), ready);
        if (actions.contains("TAKE_OVER")
                && events.existsByBusinessTypeAndBusinessNoAndActionAndOperatorIdAndOccurredAtGreaterThanEqual(
                AuditBusinessType.REPAIR, order.getRepairNo(), "TAKE_OVER", operator.userId(), order.getStatusChangedAt())) {
            actions = actions.stream().filter(action -> !"TAKE_OVER".equals(action)).toList();
        }
        return new WorkflowView(records, issues, actions, name(people.get(order.getCurrentHandlerId())));
    }

    /** 仅按单内派工保存的排班编号查一次，不能按员工当前排班反推历史批次。 */
    private Map<Long, EmployeeShiftSchedule> schedules(List<RepairAssignment> history) {
        Set<Long> ids = history.stream().map(RepairAssignment::getScheduleId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : shifts.findAllById(ids).stream()
                .collect(Collectors.toMap(EmployeeShiftSchedule::getId, Function.identity()));
    }

    private RepairExceptionDTO problem(OperatorContext operator, RepairOrder order, RepairException problem,
                                       RepairAssignment assignment, Map<Long, UserInfo> people) {
        UserInfo employee = assignment == null ? null : people.get(assignment.getEmployeeId());
        return RepairExceptionDTO.of(problem, access.canApprove(operator, order, problem, assignment, employee),
                access.canResolveHelper(operator, order, problem, assignment));
    }

    private String name(UserInfo user) {
        return user == null ? null : user.displayLabel();
    }

    /** 详情和写动作共用的实时权限快照，仅在当前事务内使用。 */
    record WorkflowView(List<RepairAssignmentDTO> assignments, List<RepairExceptionDTO> exceptions,
                        List<String> actions, String handlerName) {
    }
}
