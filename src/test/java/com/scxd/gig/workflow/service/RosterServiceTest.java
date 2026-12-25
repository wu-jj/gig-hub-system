package com.scxd.gig.workflow.service;

import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.AssignType;
import com.scxd.gig.repair.enums.RepairObjectType;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairUrgency;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.security.authentication.role.domain.PermissionInfo;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.dto.ShiftDTO;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.ReportingLine;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import com.scxd.gig.workflow.entity.WorkflowRule;
import com.scxd.gig.workflow.repository.DeadlineRepository;
import com.scxd.gig.workflow.repository.ReportingLineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 核对排班跨午夜边界、代班归属、临时授权回收及管理范围。 */
class RosterServiceTest {

    private final WorkshopRepository shops = mock(WorkshopRepository.class);
    private final ShiftRepository shifts = mock(ShiftRepository.class);
    private final ReportingLineRepository lines = mock(ReportingLineRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final RosterService roster = new RosterService(shops, users, shifts, lines);
    private final LocalDateTime start = LocalDateTime.of(2026, 12, 12, 20, 0);

    @Test
    @DisplayName("跨年夜班由代班人承接，交班整点起只允许次日白班及对应值班主任")
    void switchDutyAtNewYear() {
        LocalDateTime night = LocalDateTime.of(2026, 12, 31, 20, 0);
        LocalDateTime morning = night.plusHours(12);
        EmployeeShiftSchedule first = duty(1L, night, "NIGHT", 2L);
        first.setAttendanceStatus("LEAVE");
        first.setSubstituteId(6L);
        EmployeeShiftSchedule second = duty(2L, morning, "DAY", 7L);
        Workshop workshop = shop(5L);
        workshop.setFactoryId(3L);
        when(shops.findById(5L)).thenReturn(Optional.of(workshop));
        when(users.findById(2L)).thenReturn(Optional.of(person(BizRole.WORKSHOP_DIRECTOR, 3L)));
        when(users.findById(7L)).thenReturn(Optional.of(person(BizRole.WORKSHOP_DIRECTOR, 3L)));
        when(shifts.active(5L, morning.minusSeconds(1))).thenReturn(List.of(first));
        when(shifts.active(5L, morning)).thenReturn(List.of(second));
        when(shifts.future(4L, 5L, night)).thenReturn(List.of(first, second));
        when(shifts.future(6L, 5L, night)).thenReturn(List.of(first));

        assertThat(first.contains(morning.minusSeconds(1))).isTrue();
        assertThat(first.contains(morning)).isFalse();
        assertThat(second.contains(morning)).isTrue();
        assertThat(roster.shiftFor(6L, 5L, night)).isSameAs(first);
        assertThat(roster.shiftFor(4L, 5L, night)).isSameAs(second);
        assertThatThrownBy(() -> roster.shiftFor(4L, 5L, night, 1L)).isInstanceOf(ServiceException.class);
        assertThat(roster.dutyLeader(6L, 5L, morning.minusSeconds(1))).isEqualTo(2L);
        assertThat(roster.dutyLeader(4L, 5L, morning)).isEqualTo(7L);
    }

    private EmployeeShiftSchedule duty(long id, LocalDateTime begin, String type, long leader) {
        EmployeeShiftSchedule shift = new EmployeeShiftSchedule();
        shift.setId(id);
        shift.setEmployeeId(4L);
        shift.setWorkshopId(5L);
        shift.setShiftDate(begin.toLocalDate());
        shift.setShiftType(type);
        shift.setStartAt(begin);
        shift.setEndAt(begin.plusHours(12));
        shift.setAttendanceStatus("NORMAL");
        shift.setDutyLeaderId(leader);
        return shift;
    }

    @Test
    @DisplayName("夜班验收跨零点逐级转主任、经理、厂长，顶层保留待办且重复扫描不重发")
    void confirmationEscalatesThroughEligibleSuperiors() {
        hierarchy(HandlerSelection.CONFIRM);
        when(users.findById(2L)).thenReturn(Optional.of(person(BizRole.WORKSHOP_DIRECTOR, 3L, HandlerSelection.CONFIRM)));
        when(users.findById(8L)).thenReturn(Optional.of(person(BizRole.PRODUCTION_MANAGER, 3L, HandlerSelection.CONFIRM)));
        ReportingLine scope = line("DIRECT", 8L);
        scope.setWorkshopId(5L);
        when(lines.findByLeaderIdAndStatus(8L, "ENABLED")).thenReturn(List.of(scope));
        LocalDateTime submitted = start.plusHours(3).plusMinutes(50);
        when(shifts.active(5L, submitted)).thenReturn(List.of(duty(1L, start, "NIGHT", 2L)));
        Long director = roster.confirmationLeader(4L, 5L, submitted);
        assertThat(director).isEqualTo(2L);
        RepairOrder order = RepairOrder.dispatched("R1", 3L, 5L, RepairObjectType.EQUIPMENT, 7L, "M01", "机床",
                null, "机床", "M01", null, "异响", null, RepairUrgency.NORMAL, null, null,
                AssignType.DESIGNATED, 4L, "主修", 2L, "主任", start);
        order.transition(RepairOrderStatus.WAIT_CONFIRM, director, submitted);
        RepairOrderRepository orders = mock(RepairOrderRepository.class);
        when(orders.lockByRepairNo("R1")).thenReturn(Optional.of(order));
        DeadlineRepository tasks = mock(DeadlineRepository.class);
        WorkflowRuleService rules = mock(WorkflowRuleService.class);
        WorkflowRule rule = WorkflowRule.defaults(5L);
        rule.change(10, 15, 30, 20, 35, 15, 2L, start);
        when(rules.effective(5L)).thenReturn(rule);
        DeadlineService deadlines = new DeadlineService(tasks, shifts, rules, event -> {});
        AuditService audit = mock(AuditService.class);
        when(audit.recordSystem(any())).thenReturn(mock(BizEvent.class));
        NotificationService notifications = mock(NotificationService.class);
        DeadlineExecutor executor = new DeadlineExecutor(tasks, deadlines, shifts, roster, orders,
                null, null, users, null, null, audit, notifications);
        List<WorkflowDeadline> chain = new ArrayList<>();
        when(tasks.save(any(WorkflowDeadline.class))).thenAnswer(call -> {
            WorkflowDeadline task = call.getArgument(0);
            chain.add(task);
            task.setId((long) chain.size());
            return task;
        });
        deadlines.escalation("R1", 1L, true, director, 5L, submitted);
        // 每次使用上一轮实际登记的任务，避免只验证预设的收件人和层级。
        for (int index = 0; index < 3; index++) {
            WorkflowDeadline task = chain.get(index);
            LocalDateTime trigger = submitted.plusMinutes(20 + index * 35L);
            assertThat(task.getTriggerAt()).isEqualTo(trigger);
            assertThat(task.getRecipientId()).isEqualTo(order.getCurrentHandlerId());
            assertThat(task.getEscalationLevel()).isEqualTo(index);
            when(tasks.lockTask(task.getId())).thenReturn(Optional.of(task));
            executor.execute(task.getId(), "R1", () -> trigger.minusSeconds(1));
            assertThat(task.getStatus()).isEqualTo("PENDING");
            executor.execute(task.getId(), "R1", () -> trigger);
            executor.execute(task.getId(), "R1", () -> trigger.plusSeconds(1));
            assertThat(task.getStatus()).isEqualTo("DONE");
            assertThat(task.getExecutedAt()).isEqualTo(trigger);
        }
        assertThat(chain).extracting(WorkflowDeadline::getRecipientId).containsExactly(2L, 8L, 9L, 9L);
        assertThat(chain).extracting(WorkflowDeadline::getEscalationLevel).containsExactly(0, 1, 2, 2);
        assertThat(order.getEscalationLevel()).isEqualTo(2);
        assertThat(order.getCurrentHandlerId()).isEqualTo(9L);
        assertThat(order.getStatus()).isEqualTo(RepairOrderStatus.WAIT_CONFIRM);
        verify(notifications).closeTodo(2L, TodoType.REPAIR_CONFIRM, "R1", TodoStatus.INVALID);
        verify(notifications).closeTodo(8L, TodoType.REPAIR_CONFIRM, "R1", TodoStatus.INVALID);
        verify(notifications, never()).closeTodo(eq(9L), any(), any(), any());
        verify(notifications).openTodo(new TodoCommand(8L, TodoType.REPAIR_CONFIRM, AuditBusinessType.REPAIR, "R1"));
        verify(notifications).openTodo(new TodoCommand(9L, TodoType.REPAIR_CONFIRM, AuditBusinessType.REPAIR, "R1"));
        ArgumentCaptor<NotifyCommand> messages = ArgumentCaptor.forClass(NotifyCommand.class);
        verify(notifications, times(3)).notify(messages.capture());
        assertThat(messages.getAllValues()).extracting(NotifyCommand::recipientIds)
                .containsExactly(List.of(8L), List.of(9L), List.of(9L));
        assertThat(messages.getValue().title()).isEqualTo("处理已超时，仍待本人办理");
        verify(audit, times(3)).recordSystem(any());
    }

    @Test
    @DisplayName("代班人可接夜班，原员工和其他员工不得冒用此排班")
    void substitute() {
        EmployeeShiftSchedule shift = new EmployeeShiftSchedule();
        shift.setId(1L);
        shift.setEmployeeId(4L);
        shift.setStartAt(start);
        shift.setEndAt(start.plusHours(12));
        shift.setAttendanceStatus("LEAVE");
        shift.setSubstituteId(6L);
        when(shifts.future(4L, 5L, start)).thenReturn(List.of(shift));
        when(shifts.future(6L, 5L, start)).thenReturn(List.of(shift));
        assertThat(shift.contains(start.plusHours(9))).isTrue();
        assertThat(shift.contains(start.plusHours(12))).isFalse();
        assertThat(roster.shiftFor(6L, 5L, start, 1L)).isSameAs(shift);
        assertThatThrownBy(() -> roster.shiftFor(4L, 5L, start)).isInstanceOf(ServiceException.class);
        assertThat(roster.availableForDispatch(4L, 5L, start)).isFalse();
        assertThat(roster.availableForDispatch(7L, 5L, start)).isTrue();
        assertThatThrownBy(() -> roster.shiftFor(7L, 5L, start, 1L)).isInstanceOf(ServiceException.class);
        assertThat(roster.shiftFor(7L, 5L, start)).isNull();
    }

    @Test
    @DisplayName("经理只有协调权时跳过该级，具有实际验收权的厂长可直接接手")
    void skipCoordinatorWithoutAcceptance() {
        hierarchy(HandlerSelection.CONFIRM);
        HandlerSelection selection = new HandlerSelection(HandlerSelection.CONFIRM, null);
        assertThat(roster.superior(2L, 5L, start, selection)).isEqualTo(9L);
        assertThat(selection.auditReason()).isEqualTo("跳过缺少验收权限的经办人");
        assertThat(roster.needsReplacement(9L, 5L, HandlerSelection.CONFIRM, start)).isFalse();
        assertThat(roster.superior(2L, 5L, start, new HandlerSelection(HandlerSelection.COORDINATE, null)))
                .isEqualTo(8L);
    }

    @Test
    @DisplayName("上级本人申请借人时，即使具有审批权限也继续向上查找，不能自批")
    void skipApplicant() {
        hierarchy(HandlerSelection.APPROVE);
        when(users.findById(8L)).thenReturn(Optional.of(person(BizRole.PRODUCTION_MANAGER, 3L, HandlerSelection.APPROVE)));
        HandlerSelection selection = new HandlerSelection(HandlerSelection.APPROVE, 8L);
        assertThat(roster.superior(2L, 5L, start, selection)).isEqualTo(9L);
        assertThat(selection.auditReason()).contains("禁止自批");
        assertThat(roster.approvalLeader(2L, 5L, start, 8L)).isEqualTo(9L);
    }

    @Test
    @DisplayName("原值班主任兼任经理但已调出车间且无管理关系，不能继续按旧排班收单")
    void staleDirectorScheduleCannotDelegate() {
        Workshop shop = shop(5L);
        shop.setFactoryId(3L);
        when(shops.findById(5L)).thenReturn(Optional.of(shop));
        EmployeeShiftSchedule shift = new EmployeeShiftSchedule();
        shift.setAttendanceStatus("NORMAL");
        shift.setEmployeeId(4L);
        shift.setDutyLeaderId(2L);
        when(shifts.active(5L, start)).thenReturn(List.of(shift));
        UserInfo mixed = person(BizRole.WORKSHOP_DIRECTOR, 3L);
        mixed.changeAuthority("002", "已调离主任", 3L, 6L, "BOTH");
        mixed.changeRoles(Set.of(mixed.getRoles().iterator().next(),
                person(BizRole.PRODUCTION_MANAGER, 3L).getRoles().iterator().next()));
        when(users.findById(2L)).thenReturn(Optional.of(mixed));
        assertThat(roster.dutyLeader(4L, 5L, start)).isNull();
    }

    private void hierarchy(long permission) {
        Workshop shop = shop(5L);
        shop.setFactoryId(3L);
        when(shops.findById(5L)).thenReturn(Optional.of(shop));
        ReportingLine director = line("DIRECT", 8L);
        ReportingLine manager = line("DIRECT", 9L);
        manager.setUserId(8L);
        when(lines.findByWorkshopIdOrderByIdDesc(5L)).thenReturn(List.of(director, manager));
        when(users.findById(2L)).thenReturn(Optional.of(person(BizRole.WORKSHOP_DIRECTOR, 3L)));
        when(users.findById(8L)).thenReturn(Optional.of(person(BizRole.PRODUCTION_MANAGER, 3L)));
        when(users.findById(9L)).thenReturn(Optional.of(person(BizRole.FACTORY_DIRECTOR, 3L, permission)));
    }

    @Test
    @DisplayName("有效代理优先于直属上级；代理停用、跨厂或过期时恢复直属关系")
    void proxyExpires() {
        Workshop shop = shop(5L);
        shop.setFactoryId(3L);
        when(shops.findById(5L)).thenReturn(Optional.of(shop));
        ReportingLine proxy = line("PROXY", 8L);
        ReportingLine direct = line("DIRECT", 9L);
        when(lines.findByWorkshopIdOrderByIdDesc(5L)).thenReturn(List.of(direct, proxy));
        when(users.findById(2L)).thenReturn(Optional.of(person(BizRole.WORKSHOP_DIRECTOR, 3L)));
        UserInfo agent = person(BizRole.PRODUCTION_MANAGER, 3L);
        when(users.findById(8L)).thenReturn(Optional.of(agent));
        when(users.findById(9L)).thenReturn(Optional.of(person(BizRole.PRODUCTION_MANAGER, 3L)));
        assertThat(roster.superior(2L, 5L, start, new HandlerSelection(HandlerSelection.COORDINATE, null))).isEqualTo(8L);
        agent.changeEnabled(false);
        assertThat(roster.superior(2L, 5L, start, new HandlerSelection(HandlerSelection.COORDINATE, null))).isEqualTo(9L);
        agent.changeEnabled(true);
        agent.changeAuthority("8", "测试代理", 4L, null, "BOTH");
        assertThat(roster.superior(2L, 5L, start, new HandlerSelection(HandlerSelection.COORDINATE, null))).isEqualTo(9L);
        agent.changeAuthority("8", "测试代理", 3L, null, "BOTH");
        proxy.setEffectiveTo(start);
        assertThat(roster.superior(2L, 5L, start, new HandlerSelection(HandlerSelection.COORDINATE, null))).isEqualTo(9L);
    }

    private ReportingLine line(String type, Long id) {
        ReportingLine line = new ReportingLine();
        line.setUserId(2L);
        line.setLeaderId(id);
        line.setRelationType(type);
        line.setEffectiveFrom(start);
        line.setStatus("ENABLED");
        return line;
    }

    private UserInfo person(BizRole role, Long factoryId) {
        return person(role, factoryId, HandlerSelection.COORDINATE);
    }

    private UserInfo person(BizRole role, Long factoryId, long code) {
        UserInfo person = new UserInfo();
        person.changeAuthority("100", "测试员工", factoryId, 5L, "BOTH");
        RoleInfo job = new RoleInfo();
        job.setRoleId(role.getRoleId());
        PermissionInfo permission = new PermissionInfo();
        permission.setPermissionId(code);
        job.setPermissionInfos(Set.of(permission));
        person.changeRoles(Set.of(job));
        return person;
    }

    @Test
    @DisplayName("复制上周保留跨日时间，清除上周临时代班；相邻班次不重叠")
    void copyWeek() {
        ShiftDTO next = shift(start).nextWeek();
        assertThat(next.startAt()).isEqualTo(start.plusWeeks(1));
        assertThat(next.endAt()).isEqualTo(start.plusWeeks(1).plusHours(12));
        assertThat(next.attendanceStatus()).isEqualTo("NORMAL");
        assertThat(next.substituteId()).isNull();
        assertThatCode(() -> check(start.plusHours(12))).doesNotThrowAnyException();
        assertThatThrownBy(() -> check(start.plusHours(11))).isInstanceOf(ServiceException.class);
    }

    @Test
    @DisplayName("主任本车间、生产经理仅有效授权车间、厂长本厂，管理员角色不带现场权限")
    void scope() {
        when(shops.findByFactoryIdAndStatusOrderByIdAsc(3L, AssetStatus.ENABLED))
                .thenReturn(List.of(shop(5L), shop(6L)));
        ReportingLine line = new ReportingLine();
        line.setWorkshopId(6L);
        line.setStatus("ENABLED");
        line.setEffectiveFrom(TimeUtil.now().minusHours(1));
        line.setEffectiveTo(TimeUtil.now().plusHours(1));
        when(lines.findByLeaderIdAndStatus(2L, "ENABLED")).thenReturn(List.of(line));
        assertThat(roster.managedWorkshops(operator(BizRole.ADMIN))).isEmpty();
        assertThat(roster.managedWorkshops(operator(BizRole.WORKSHOP_DIRECTOR))).containsExactly(5L);
        assertThat(roster.managedWorkshops(operator(BizRole.FACTORY_DIRECTOR))).containsExactlyInAnyOrder(5L, 6L);
        assertThat(roster.managedWorkshops(operator(BizRole.PRODUCTION_MANAGER))).containsExactly(6L);
        line.setEffectiveTo(TimeUtil.now().minusMinutes(1));
        assertThat(roster.managedWorkshops(operator(BizRole.PRODUCTION_MANAGER))).isEmpty();
    }

    private Workshop shop(Long id) {
        Workshop shop = new Workshop();
        shop.setId(id);
        return shop;
    }

    private OperatorContext operator(BizRole role) {
        return new OperatorContext(2L, "op", null, null, 3L, 5L, Set.of(role), "APP", Set.of(100216L));
    }

    private void check(LocalDateTime next) {
        RosterManagementService.checkOverlaps(new ArrayList<>(List.of(shift(start), shift(next))));
    }

    private ShiftDTO shift(LocalDateTime time) {
        return new ShiftDTO(1L, 4L, 5L, time.toLocalDate(), "NIGHT", time, time.plusHours(12),
                2L, "LEAVE", 6L, null);
    }
}
