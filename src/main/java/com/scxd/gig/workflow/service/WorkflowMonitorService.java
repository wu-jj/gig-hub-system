package com.scxd.gig.workflow.service;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.notification.entity.BizTodo;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.dto.WorkflowMonitorDTO;
import com.scxd.gig.workflow.dto.WorkflowMonitorDTO.*;
import com.scxd.gig.workflow.repository.WorkflowMonitorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.scxd.gig.security.authorization.BizRole.*;
import static com.scxd.gig.workflow.dto.WorkflowMonitorDTO.State.*;

/** 按单车间批量读取同一时点的业务状态。仅返回快照，不触发提醒、认领或升级。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkflowMonitorService {
    private final WorkflowScopeService scope;
    private final CurrentOperatorService operators;
    private final WorkflowMonitorRepository data;
    private final RepairOrderRepository orders;
    private final RepairWorkflowAccess access;
    private final RosterService roster;

    /** 先校验车间范围，再按当前轮次和有效人员批量汇总，不回写任何流程记录。 */
    public WorkflowMonitorDTO snapshot(Long workshopId) {
        OperatorContext operator = operators.current();
        Workshop shop = scope.readable(operator, workshopId);
        LocalDateTime now = TimeUtil.now();
        LocalDateTime start = now.toLocalDate().atStartOfDay();
        Long factory = shop.getFactoryId();
        MonitorPeople people = new MonitorPeople(data.members(factory, workshopId),
                data.shifts(workshopId, start, start.plusDays(1)), now);
        if (!people.ids().isEmpty()) {
            for (var support : data.support(factory, workshopId, people.ids())) {
                boolean active = "ACTIVE".equals(support.getState());
                people.add(support.getUserId(), new Task("REPAIR", "", "跨车间协作", "协作",
                        active ? "协作中" : "待接单", null, false), active ? WORKING : WAITING);
            }
        }

        List<RepairOrder> local = data.repairs(factory, workshopId);
        List<RepairException> incoming = operator.permissionCodes().contains(100212L)
                ? data.approvals(factory, workshopId, operator.userId()) : List.of();
        List<RepairOrder> visible = new ArrayList<>(local);
        if (!incoming.isEmpty()) {
            List<String> numbers = incoming.stream().map(RepairException::getRepairNo).toList();
            visible.addAll(orders.findAll(access.readable(operator)
                    .and((root, query, cb) -> root.get("repairNo").in(numbers))));
        }
        List<Issue> issues = new MonitorRepairs(people, now, operator.permissionCodes().contains(100208L), roster)
                .collect(data, shop, visible, incoming);
        otherWork(shop, people, operator);
        return new WorkflowMonitorDTO(workshopId, shop.getName(), now, people.snapshot(), issues);
    }

    private void otherWork(Workshop shop, MonitorPeople people, OperatorContext operator) {
        Long workshopId = shop.getId();
        List<DebugOrder> debug = data.debugOrders(shop.getFactoryId(), workshopId);
        List<PurchaseOrder> purchases = data.purchases(shop.getFactoryId(), workshopId);
        List<String> debugNos = debug.stream().map(DebugOrder::getOrderNo).toList();
        List<String> numbers = new ArrayList<>(debugNos);
        purchases.forEach(p -> numbers.add(p.getPurchaseNo()));
        if (numbers.isEmpty()) return;
        Map<String, List<BizTodo>> todos = data.todos(numbers).stream().collect(Collectors.groupingBy(BizTodo::getBizNo));
        boolean home = workshopId.equals(operator.workshopId());
        if (!debug.isEmpty()) {
            Map<String, DebugRound> rounds = data.inspections(debugNos).stream()
                    .collect(Collectors.toMap(DebugRound::getOrderNo, r -> r));
            boolean detail = operator.permissionCodes().contains(100112L);
            boolean all = operator.isAdmin() || home && operator.hasAny(WORKSHOP_DIRECTOR, INSPECTOR);
            Set<String> mine = detail && home && !all ? new HashSet<>(data.dispatched(debugNos, operator.userId())) : Set.of();
            for (DebugOrder order : debug) {
                String no = order.getOrderNo();
                debugWork(people, order, rounds.get(no), todos.getOrDefault(no, List.of()), detail && (all || mine.contains(no)));
            }
        }
        for (PurchaseOrder order : purchases) {
            boolean open = operator.permissionCodes().contains(100307L) && (operator.isAdmin() || home
                    && (operator.hasAny(WORKSHOP_DIRECTOR, REPAIR_SUPERVISOR)
                    || operator.userId().equals(order.getRequesterId()) || operator.userId().equals(order.getCurrentReceiverId())));
            purchaseWork(people, order, todos.getOrDefault(order.getPurchaseNo(), List.of()), open);
        }
    }

    /** 未领取仅计入实际候选人的待办；领取后仅保留当前轮检验员。 */
    private void debugWork(MonitorPeople people, DebugOrder order, DebugRound round, List<BizTodo> todos, boolean open) {
        String no = order.getOrderNo();
        String summary = order.getMachineCode() + " · " + order.getProductModel();
        switch (order.getStatus()) {
            case WAIT_ACCEPT -> people.add(order.getCurrentAssigneeId(), new Task("DEBUG", no, summary, "调试",
                    "待接单", order.getLatestDispatchedAt(), open), WAITING);
            case DEBUGGING, REWORKING -> people.add(order.getCurrentAssigneeId(), new Task("DEBUG", no, summary, "调试",
                    order.getStatus() == DebugOrderStatus.DEBUGGING ? "调试中" : "返工中", order.getUpdatedTime(), open), WORKING);
            case WAIT_INSPECT -> {
                if (round == null) return;
                if (round.getClaimedBy() != null) {
                    people.add(round.getClaimedBy(), new Task("DEBUG", no, summary, "检验", "检验中", round.getClaimedAt(), open), WORKING);
                } else {
                    todos.stream().filter(t -> t.getBizType() == AuditBusinessType.DEBUG && t.getType() == TodoType.DEBUG_INSPECT_CLAIM)
                            .forEach(t -> people.add(t.getOwnerId(), new Task("DEBUG", no, summary, "检验", "待领取", round.getSubmittedAt(), open), WAITING));
                }
            }
            case PENDING_PREP -> todos.stream().filter(t -> t.getBizType() == AuditBusinessType.DEBUG
                            && (t.getType() == TodoType.DEBUG_PREP || t.getType() == TodoType.DEBUG_FEEDBACK_HANDLE))
                    .forEach(t -> people.add(t.getOwnerId(), new Task("DEBUG", no, summary, "准备",
                            t.getType() == TodoType.DEBUG_PREP ? "待准备" : "待处理反馈", order.getUpdatedTime(), open), WAITING));
            default -> { }
        }
    }

    /** 已批准尚未登记采购时没有具名承办人，不能把申请人或审批人当作采购人。 */
    private void purchaseWork(MonitorPeople people, PurchaseOrder order, List<BizTodo> todos, boolean open) {
        String no = order.getPurchaseNo();
        String summary = "关联维修 " + order.getRepairNo();
        switch (order.getStatus()) {
            case PENDING_APPROVAL -> todos.stream().filter(t -> t.getBizType() == AuditBusinessType.PURCHASE
                            && t.getType() == TodoType.PURCHASE_APPROVAL)
                    .forEach(t -> people.add(t.getOwnerId(), new Task("PURCHASE", no, summary, "审批", "待审批",
                            order.getSubmittedAt(), open), WAITING));
            case PROCURING -> people.add(order.getProcuringBy(), new Task("PURCHASE", no, summary, "采购",
                    "采购中", order.getProcuringAt(), open), WORKING);
            case ARRIVED -> people.add(order.getCurrentReceiverId(), new Task("PURCHASE", no, summary, "领用",
                    "待领用", order.getArrivedAt(), open), WAITING);
            default -> { }
        }
    }
}
