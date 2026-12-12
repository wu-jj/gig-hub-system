package com.scxd.gig.workflow.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.WorkshopRepository;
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
import com.scxd.gig.workflow.repository.ReportingLineRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
                2L, "LEAVE", 6L);
    }
}
