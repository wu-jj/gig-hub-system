package com.scxd.gig.workflow.service;

import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.workflow.dto.WorkflowMonitorDTO.*;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.repository.WorkflowMonitorRepository;
import lombok.RequiredArgsConstructor;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.scxd.gig.repair.enums.RepairOrderStatus.*;
import static com.scxd.gig.workflow.dto.WorkflowMonitorDTO.State.*;
import static com.scxd.gig.workflow.service.DeadlineService.*;

/** 一次监控请求内的维修任务和异常归并。按业务单、计时类型与来源联合定位，避免不同表的编号相撞。 */
@RequiredArgsConstructor
final class MonitorRepairs {
    private final MonitorPeople people;
    private final LocalDateTime now;
    private final boolean canOpen;
    private final RosterService roster;
    private final Map<Long, Long> departments = new HashMap<>();
    private final Map<Handler, Boolean> unavailable = new HashMap<>();
    private final Map<Long, String> names = new HashMap<>();
    private final Map<Source, List<WorkflowDeadline>> timers = new HashMap<>();
    private final Map<String, Issue> issues = new LinkedHashMap<>();

    private record Handler(Long id, Long workshopId, long permission) {}
    private record Source(String no, String type, Long id) {}

    List<Issue> collect(WorkflowMonitorRepository data, Workshop shop, List<RepairOrder> orders,
                        List<RepairException> incoming) {
        List<String> numbers = orders.stream().map(RepairOrder::getRepairNo).toList();
        if (numbers.isEmpty()) return List.of();
        Set<String> local = orders.stream().filter(o -> shop.getId().equals(o.getWorkshopId()))
                .map(RepairOrder::getRepairNo).collect(Collectors.toSet());
        List<RepairException> problems = local.isEmpty() ? new ArrayList<>() : new ArrayList<>(data.problems(local));
        Set<String> visible = new HashSet<>(numbers);
        incoming.stream().filter(e -> visible.contains(e.getRepairNo())).forEach(problems::add);
        Map<String, List<RepairException>> byOrder = problems.stream().collect(Collectors.groupingBy(RepairException::getRepairNo));
        List<RepairAssignment> items = data.assignments(numbers);
        Map<String, List<RepairAssignment>> assigned = items.stream().collect(Collectors.groupingBy(RepairAssignment::getRepairNo));
        Set<Long> contacts = new HashSet<>();
        for (RepairOrder order : orders) {
            if (local.contains(order.getRepairNo())) {
                contacts.add(order.getAssigneeId());
                contacts.add(order.getCurrentHandlerId());
            }
        }
        Set<Long> invited = incoming.stream().map(RepairException::getAssignmentId).collect(Collectors.toSet());
        items.stream().filter(a -> local.contains(a.getRepairNo()) || invited.contains(a.getId()))
                .map(RepairAssignment::getEmployeeId).forEach(contacts::add);
        problems.stream().map(RepairException::getHandlerId).forEach(contacts::add);
        contacts.remove(null);
        if (!contacts.isEmpty()) {
            for (var contact : data.contacts(shop.getFactoryId(), contacts)) {
                names.put(contact.getUserId(), contact.getLabel());
                departments.put(contact.getUserId(), contact.getWorkshopId());
            }
        }
        for (WorkflowDeadline d : data.timers(numbers)) {
            timers.computeIfAbsent(new Source(d.getBizNo(), d.getTaskType(), d.getSourceId()), k -> new ArrayList<>()).add(d);
        }
        for (RepairOrder order : orders) {
            String no = order.getRepairNo();
            if (!order.getStatus().isTerminal()) {
                process(order, assigned.getOrDefault(no, List.of()), byOrder.getOrDefault(no, List.of()), local.contains(no));
            }
        }
        return issues.values().stream().sorted(Comparator.comparing(Issue::overdue).reversed()
                .thenComparing(Comparator.comparingInt(Issue::level).reversed())
                .thenComparing(Issue::since, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Issue::key)).toList();
    }

    private void process(RepairOrder order, List<RepairAssignment> assignments, List<RepairException> problems, boolean local) {
        String no = order.getRepairNo();
        String summary = summary(order);
        if (order.getStatus() == WAIT_CONFIRM) {
            if (local) issue(order, summary, "WAIT_CONFIRM", order.getAssigneeId(), order.getCurrentHandlerId(),
                    order.getStatusChangedAt(), new Source(no, CONFIRM_TIMEOUT, order.getCurrentRoundNo().longValue()), true);
            return;
        }
        Map<Long, RepairAssignment> byId = new HashMap<>();
        assignments.forEach(a -> byId.put(a.getId(), a));
        Set<Long> reported = new HashSet<>();
        boolean mainIssue = false;
        for (RepairException e : problems) {
            RepairAssignment item = byId.get(e.getAssignmentId());
            if (item == null || !e.isOpen() || !current(order, item, e)) continue;
            if (!item.isHelper() && mainIssue) continue;
            if (!reported.add(item.getId())) continue;
            if (!item.isHelper()) mainIssue = true;
            issue(order, summary, e.getExceptionType(), item.getEmployeeId(), e.getHandlerId(), e.getReportedAt(),
                    new Source(no, EXCEPTION_TIMEOUT, e.getId()), !item.isHelper());
        }
        // 外单只展示当前登录人负责的借人审批，不展开同单主修、协作或其他异常。
        if (!local) return;
        if (!mainIssue && (order.getStatus() == WAIT_HANDOVER || order.getStatus() == WAIT_COORDINATION)) {
            issue(order, summary, order.getStatus() == WAIT_HANDOVER ? "HANDOVER" : "WAIT_COORDINATION",
                    order.getAssigneeId(), order.getCurrentHandlerId(), order.getStatusChangedAt(), null, true);
        }
        for (RepairAssignment item : assignments) {
            if (!item.isEffective() || item.getEndedAt() != null || !item.getRoundNo().equals(order.getCurrentRoundNo())) continue;
            if (!item.isHelper() && (!item.getId().equals(order.getCurrentAssignmentId())
                    || !item.getEmployeeId().equals(order.getAssigneeId()))) continue;
            Long worker = item.getEmployeeId();
            if (item.getScheduleId() == null) {
                issue(order, summary, MISSING_SHIFT, worker, null, item.getAssignedAt(),
                        new Source(no, MISSING_SHIFT, item.getId()), false);
            }
            if (pending(item) && !reported.contains(item.getId())) {
                issue(order, summary, "UNANSWERED", worker, worker, item.getAssignedAt(),
                        new Source(no, RECEIPT_TIMEOUT, item.getId()), false);
            }
            employeeTask(order, item, summary);
        }
    }

    /** 列表只取简短故障摘要；完整原文仍由维修详情鉴权后返回。 */
    private String summary(RepairOrder order) {
        String code = order.getObjectCode() == null ? order.getMachineCode() : order.getObjectCode();
        String label = code == null || code.isBlank() ? order.getObjectName() : code + " " + order.getObjectName();
        String fault = order.getFaultDescription();
        if (fault == null || fault.isBlank()) return label;
        if (fault.codePointCount(0, fault.length()) > 60) {
            fault = fault.substring(0, fault.offsetByCodePoints(0, 60)) + "…";
        }
        return label + " · " + fault;
    }

    /** 拒接、交接和协作失效会先结束派工。返工无人可派时，交接异常绑定上一轮原主修。 */
    private boolean current(RepairOrder order, RepairAssignment a, RepairException e) {
        boolean sameRound = a.getRoundNo().equals(order.getCurrentRoundNo());
        if ("HANDOVER".equals(e.getExceptionType())) {
            return !a.isHelper() && order.getStatus() == WAIT_HANDOVER
                    && (sameRound || a.getRoundNo() == order.getCurrentRoundNo() - 1)
                    && (order.getStatusChangedAt() == null || !e.getReportedAt().isBefore(order.getStatusChangedAt()));
        }
        if (!sameRound || !a.isHelper() && !a.getId().equals(order.getCurrentAssignmentId())) return false;
        return switch (e.getExceptionType()) {
            case "HELPER_APPROVAL" -> a.isHelper() && "WAIT_APPROVAL".equals(a.getStatus());
            case "HELPER_INVALID" -> a.isHelper() && "HELPER_INVALID".equals(a.getEndReason());
            case "DECLINE" -> "DECLINE".equals(a.getEndReason());
            case "TIMEOUT" -> pending(a);
            case "ASSIST" -> a.isEffective();
            default -> false;
        };
    }

    private void employeeTask(RepairOrder order, RepairAssignment item, String summary) {
        String status;
        State state;
        LocalDateTime since = item.getAssignedAt();
        if (pending(item)) {
            status = "待接单";
            state = WAITING;
        } else if (item.isHelper()) {
            status = "协作中";
            since = item.getRespondedAt();
            state = WORKING;
        } else {
            since = order.getStatusChangedAt();
            switch (order.getStatus()) {
                case REPAIRING -> { status = "维修中"; state = WORKING; }
                case PURCHASING -> { status = "待料"; state = BLOCKED; }
                case WAIT_COORDINATION -> { status = "待协调"; state = BLOCKED; }
                case ACCEPTED -> { status = "待开工"; state = WAITING; }
                case REWORKING -> { status = "返工待开工"; state = WAITING; }
                default -> { return; }
            }
        }
        people.add(item.getEmployeeId(), new Task("REPAIR", order.getRepairNo(), summary,
                item.isHelper() ? "协作" : "主修", status, since, canOpen), state);
    }

    /**
     * 原经办人调岗或授权过期后，不能继续算作他的待办。只在本次快照内按人、车间和权限复用判断。
     * 借人审批取被借人员所在车间；接单本人无须具备领导办理权。
     */
    private Long currentHandler(RepairOrder order, String type, Long worker, Long handler) {
        if (handler == null || !names.containsKey(handler)) return null;
        if ("UNANSWERED".equals(type)) return handler;
        boolean approval = "HELPER_APPROVAL".equals(type);
        Long workshopId = approval ? departments.get(worker) : order.getWorkshopId();
        if (workshopId == null || approval && workshopId.equals(order.getWorkshopId())) return null;
        long permission = approval ? HandlerSelection.APPROVE
                : "WAIT_CONFIRM".equals(type) ? HandlerSelection.CONFIRM : HandlerSelection.COORDINATE;
        Handler key = new Handler(handler, workshopId, permission);
        return unavailable.computeIfAbsent(key, k ->
                roster.needsReplacement(k.id(), k.workshopId(), k.permission(), now)) ? null : handler;
    }

    private void issue(RepairOrder order, String summary, String type, Long worker, Long handler,
                       LocalDateTime since, Source source, boolean main) {
        String no = order.getRepairNo();
        String key = no + "/" + type + "/" + (source == null ? order.getCurrentRoundNo().longValue() : source.id());
        int level = main && order.getEscalationLevel() != null ? order.getEscalationLevel() : 0;
        LocalDateTime deadline = null;
        // 无负责人时 recipientId 仅定位重查；保留下次触发时间，但不能据此虚构经办人或判定逾期。
        List<WorkflowDeadline> history = timers.getOrDefault(source, List.of());
        for (WorkflowDeadline d : history) {
            if (!"PENDING".equals(d.getStatus()) || handler != null && !handler.equals(d.getRecipientId())) continue;
            if (d.getEscalationLevel() < level) continue;
            if (d.getEscalationLevel() > level) deadline = null;
            level = d.getEscalationLevel();
            if (deadline == null || d.getTriggerAt().isBefore(deadline)) deadline = d.getTriggerAt();
        }
        boolean overdue = "TIMEOUT".equals(type) || handler != null && deadline != null && !deadline.isAfter(now);
        for (WorkflowDeadline d : history) {
            if ("DONE".equals(d.getStatus()) && d.getEscalationLevel() == level && d.getRecipientId().equals(handler)
                    && !d.getTriggerAt().isAfter(now)) overdue = true;
        }
        Long owner = currentHandler(order, type, worker, handler);
        issues.putIfAbsent(key, new Issue(key, no, summary, type, order.getStatus().name(), names.get(worker),
                owner, names.get(owner), since, deadline, level, overdue, canOpen));
        if (owner == null || "UNANSWERED".equals(type)) return;
        String role = switch (type) {
            case "WAIT_CONFIRM" -> "待验收";
            case "HELPER_APPROVAL" -> "增援审批";
            case "HANDOVER" -> "交接";
            default -> "协调";
        };
        people.add(owner, new Task("REPAIR", no, summary, role, switch (type) {
            case "WAIT_CONFIRM" -> "待验收";
            case "HELPER_APPROVAL" -> "待审批";
            case "HANDOVER" -> "待交接";
            default -> "待协调";
        }, since, canOpen), WAITING);
    }
}
