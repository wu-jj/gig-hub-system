package com.scxd.gig.workflow.service;

import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.workflow.dto.WorkflowMonitorDTO.*;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.repository.WorkflowMonitorRepository.Member;

import java.time.LocalDateTime;
import java.util.*;

/** 仅在一次快照内使用。花名册限定人员范围，不能从协作、代班或待办反向扩充。 */
final class MonitorPeople {
    private final Map<Long, Worker> workers = new LinkedHashMap<>();
    private final LocalDateTime now;

    MonitorPeople(List<Member> members, List<EmployeeShiftSchedule> shifts, LocalDateTime now) {
        this.now = now;
        for (Member member : members) {
            BizRole role = BizRole.of(member.getRoleId(), null);
            if (role != null) {
                workers.computeIfAbsent(member.getUserId(), id -> new Worker(id, member.getLabel())).roles.add(role);
            }
        }
        workers.values().removeIf(worker -> worker.roles.contains(BizRole.ADMIN));
        for (EmployeeShiftSchedule shift : shifts) {
            select(shift.getEmployeeId(), shift);
            if (shift.getSubstituteId() != null) select(shift.getSubstituteId(), shift);
        }
    }

    Set<Long> ids() {
        return workers.keySet();
    }

    private void select(Long id, EmployeeShiftSchedule shift) {
        Worker worker = workers.get(id);
        if (worker == null) return;
        if (worker.shift == null || priority(id, shift) < priority(id, worker.shift)
                || (!worker.shift.getEndAt().isAfter(now) && shift.getEndAt().isAfter(worker.shift.getEndAt()))) {
            worker.shift = shift;
        }
    }

    /** 当班优先于请假记录，再选今日下一班、最近结束的班次。 */
    private int priority(Long id, EmployeeShiftSchedule shift) {
        if (shift.contains(now)) return id.equals(shift.workerId()) ? 0 : 1;
        return shift.getStartAt().isAfter(now) ? 2 : 3;
    }

    void add(Long id, Task task, State state) {
        Worker worker = workers.get(id);
        if (worker == null) return;
        String key = task.bizType() + "/" + task.bizNo();
        worker.tasks.merge(key, new Work(task, state), (a, b) -> a.state.compareTo(b.state) <= 0 ? a : b);
    }

    List<Person> snapshot() {
        return workers.values().stream().map(worker -> worker.person(now)).toList();
    }

    private record Work(Task task, State state) {}

    private static final class Worker {
        final Long id;
        final String name;
        final Set<BizRole> roles = EnumSet.noneOf(BizRole.class);
        final Map<String, Work> tasks = new LinkedHashMap<>();
        EmployeeShiftSchedule shift;

        Worker(Long id, String name) {
            this.id = id;
            this.name = name;
        }

        Person person(LocalDateTime now) {
            boolean on = shift != null && id.equals(shift.workerId()) && shift.contains(now);
            State idle = on ? State.IDLE : shift == null ? State.UNSCHEDULED : State.OFF_SHIFT;
            // 在办优先级依次为处理中、需协调、等待；班外未交接的工单仍显示。
            State state = tasks.values().stream().map(Work::state).min(State::compareTo).orElse(idle);
            return new Person(id, name, roles.stream().map(BizRole::getRoleName).toList(), label(),
                    shift == null ? null : shift.getStartAt(), shift == null ? null : shift.getEndAt(),
                    on, state, tasks.values().stream().map(Work::task).toList());
        }

        String label() {
            if (shift == null) return "未排班";
            if (!id.equals(shift.workerId())) {
                return switch (shift.getAttendanceStatus()) {
                    case "REST" -> "休息";
                    case "LEAVE" -> "请假";
                    default -> "调班";
                };
            }
            String label = switch (shift.getShiftType()) {
                case "NIGHT" -> "夜班";
                case "TEMP" -> "临时班";
                case "OVERTIME" -> "加班";
                default -> "白班";
            };
            return id.equals(shift.getEmployeeId()) ? label : label + "（代班）";
        }
    }
}
