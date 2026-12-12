package com.scxd.gig.workflow.service;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.TimeUtil;
import com.scxd.gig.workflow.entity.ReportingLine;
import com.scxd.gig.workflow.repository.ReportingLineRepository;
import com.scxd.gig.workflow.repository.RosterLockRepository;
import com.scxd.gig.workflow.repository.ShiftRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.scxd.gig.security.authorization.BizRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 使用真实的排班范围判定，分别核对查询、规则编辑及等待车间锁后的授权。 */
class WorkflowScopeServiceTest {

    private static final Set<Long> ALL = Set.of(100216L, 100219L, 100220L);
    private final CurrentOperatorService operators = mock(CurrentOperatorService.class);
    private final WorkshopRepository shops = mock(WorkshopRepository.class);
    private final RosterLockRepository locks = mock(RosterLockRepository.class);
    private final ReportingLineRepository lines = mock(ReportingLineRepository.class);
    private final RosterService roster = new RosterService(shops, mock(UserRepository.class),
            mock(ShiftRepository.class), lines);
    private final WorkflowScopeService scope = new WorkflowScopeService(operators, shops, locks, roster);
    private final Workshop home = shop(5L, 3L);
    private final Workshop other = shop(6L, 3L);
    private final Workshop remote = shop(7L, 4L);

    @BeforeEach
    void setUp() {
        when(shops.findByFactoryIdAndStatusOrderByIdAsc(3L, AssetStatus.ENABLED)).thenReturn(List.of(home, other));
        for (Workshop shop : List.of(home, other, remote)) {
            when(shops.findById(shop.getId())).thenReturn(Optional.of(shop));
            when(locks.lockForRule(shop.getId())).thenReturn(shop);
        }
    }

    @Test
    @DisplayName("管理员可跨厂维护启用车间，停用及不存在的车间均不可读写")
    void adminChecksEnabledShop() {
        OperatorContext admin = web(ADMIN);
        when(operators.current()).thenReturn(admin);
        assertThat(scope.lockForSave(7L)).isSameAs(admin);
        home.setStatus(AssetStatus.DISABLED);
        assertDenied(5L);
        assertDenied(99L);
    }

    @Test
    @DisplayName("未绑定具体车间的厂长可维护本厂各车间，禁止跨厂")
    void factoryDirector() {
        OperatorContext director = web(FACTORY_DIRECTOR);
        when(operators.current()).thenReturn(director);
        assertThat(scope.readable(5L)).isSameAs(home);
        assertThat(scope.lockForSave(6L)).isSameAs(director);
        assertThat(scope.editable(director, remote)).isFalse();
        assertDenied(7L);
    }

    @Test
    @DisplayName("经理只能维护本厂有效授权车间，跨厂汇报关系不能扩大管理范围")
    void managerNeedsDelegationInOwnFactory() {
        OperatorContext manager = web(PRODUCTION_MANAGER);
        when(operators.current()).thenReturn(manager);
        when(lines.findByLeaderIdAndStatus(8L, "ENABLED")).thenReturn(List.of(line(6L), line(7L)));
        assertThat(roster.delegatedToManager(manager, 6L)).isTrue();
        assertThat(scope.lockForSave(6L)).isSameAs(manager);
        assertDenied(5L);
        assertThat(scope.editable(manager, remote)).isFalse();
        assertDenied(7L);
    }

    @Test
    @DisplayName("已过期和未生效的临时授权均不能赋予经理查询或维护权限")
    void managerOutsideTimeWindow() {
        OperatorContext manager = web(PRODUCTION_MANAGER);
        when(operators.current()).thenReturn(manager);
        ReportingLine expired = line(5L);
        expired.setEffectiveTo(TimeUtil.now().minusMinutes(1));
        ReportingLine future = line(5L);
        future.setEffectiveFrom(TimeUtil.now().plusMinutes(10));
        when(lines.findByLeaderIdAndStatus(8L, "ENABLED")).thenReturn(List.of(expired, future));
        assertThat(roster.delegatedToManager(manager, 5L)).isFalse();
        assertDenied(5L);
    }

    @Test
    @DisplayName("车间主任即使获得维护权限码及汇报关系也只能查询本车间")
    void directorReadOnly() {
        OperatorContext director = web(WORKSHOP_DIRECTOR);
        when(operators.current()).thenReturn(director);
        when(lines.findByLeaderIdAndStatus(8L, "ENABLED")).thenReturn(List.of(line(5L)));
        assertThat(roster.delegatedToManager(director, 5L)).isFalse();
        assertThat(scope.readable(5L)).isSameAs(home);
        assertThat(scope.editable(director, home)).isFalse();
        assertThatThrownBy(() -> scope.lockForSave(5L)).isInstanceOf(ForbiddenException.class);
        assertDenied(6L);
    }

    @Test
    @DisplayName("主任兼经理能读本车间，但仅能维护拥有经理授权的另一车间")
    void mixedRoleCannotBorrowDirectorScope() {
        OperatorContext mixed = web(WORKSHOP_DIRECTOR, PRODUCTION_MANAGER);
        when(operators.current()).thenReturn(mixed);
        when(lines.findByLeaderIdAndStatus(8L, "ENABLED")).thenReturn(List.of(line(6L)));
        assertThat(scope.readable(5L)).isSameAs(home);
        assertThatThrownBy(() -> scope.lockForSave(5L)).isInstanceOf(ForbiddenException.class);
        verify(locks, never()).lockForRule(5L);
        assertThat(scope.lockForSave(6L)).isSameAs(mixed);
    }

    @Test
    @DisplayName("普通员工和维修主管即使具备全部相关权限码也不得进入领导管理")
    void nonLeader() {
        for (BizRole role : List.of(REPAIRER, DEBUGGER, INSPECTOR, REPAIR_SUPERVISOR)) {
            when(operators.current()).thenReturn(web(role));
            assertDenied(5L);
        }
    }

    @Test
    @DisplayName("管理员也必须同时具备两项查询权限，缺维护权限时只读")
    void requireExplicitPermissions() {
        for (Set<Long> incomplete : List.of(Set.of(100216L, 100220L), Set.of(100219L, 100220L))) {
            when(operators.current()).thenReturn(operator("WEB", incomplete, ADMIN));
            assertDenied(5L);
        }
        when(operators.current()).thenReturn(operator("WEB", Set.of(100216L, 100219L), ADMIN));
        assertThat(scope.readable(5L)).isSameAs(home);
        assertThatThrownBy(() -> scope.lockForSave(5L)).isInstanceOf(ForbiddenException.class);
        verify(locks, never()).lockForRule(5L);
    }

    @Test
    @DisplayName("APP 端管理员、厂长和已授权经理即使拥有维护权限也只读")
    void appReadOnly() {
        when(lines.findByLeaderIdAndStatus(8L, "ENABLED")).thenReturn(List.of(line(5L)));
        for (BizRole role : List.of(ADMIN, FACTORY_DIRECTOR, PRODUCTION_MANAGER)) {
            OperatorContext app = operator("APP", ALL, role);
            when(operators.current()).thenReturn(app);
            assertThat(scope.readable(5L)).isSameAs(home);
            assertThat(scope.editable(app, home)).isFalse();
            assertThatThrownBy(() -> scope.lockForSave(5L)).isInstanceOf(ForbiddenException.class);
        }
        verify(locks, never()).lockForRule(5L);
    }

    @Test
    @DisplayName("等待锁期间经理临时授权过期，即使仍兼任主任也不能保存")
    void expiredWhileWaitingForLock() {
        when(operators.current()).thenReturn(web(WORKSHOP_DIRECTOR, PRODUCTION_MANAGER));
        ReportingLine grant = line(5L);
        when(lines.findByLeaderIdAndStatus(8L, "ENABLED")).thenReturn(List.of(grant));
        when(locks.lockForRule(5L)).thenAnswer(invocation -> {
            grant.setEffectiveTo(TimeUtil.now().minusMinutes(1));
            return home;
        });
        assertThatThrownBy(() -> scope.lockForSave(5L)).isInstanceOf(ForbiddenException.class);
        verify(locks).lockForRule(5L);
    }

    @Test
    @DisplayName("等待锁期间收回查询权限，即使仍有维护权限也禁止保存")
    void queryPermissionRevokedWhileWaiting() {
        when(operators.current()).thenReturn(web(FACTORY_DIRECTOR),
                operator("WEB", Set.of(100216L, 100220L), FACTORY_DIRECTOR));
        assertThatThrownBy(() -> scope.lockForSave(5L)).isInstanceOf(ForbiddenException.class);
        verify(locks).lockForRule(5L);
    }

    @Test
    @DisplayName("取得锁后发现车间已停用或被移出本厂，禁止保存")
    void shopChangedWhileWaiting() {
        when(operators.current()).thenReturn(web(FACTORY_DIRECTOR));
        Workshop disabled = shop(5L, 3L);
        disabled.setStatus(AssetStatus.DISABLED);
        when(locks.lockForRule(5L)).thenReturn(disabled, shop(5L, 4L));
        assertThatThrownBy(() -> scope.lockForSave(5L)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> scope.lockForSave(5L)).isInstanceOf(ForbiddenException.class);
        verify(locks, times(2)).lockForRule(5L);
    }

    @Test
    @DisplayName("先清理规则预检的一级缓存，再获取车间写锁，防止等待期间的权限变更被旧实体遮蔽")
    void ruleLockClearsReadOnlyPreview() {
        EntityManager manager = mock(EntityManager.class);
        RosterLockRepository repository = new RosterLockRepository(manager);
        repository.lockForRule(5L);
        var order = inOrder(manager);
        order.verify(manager).clear();
        order.verify(manager).find(Workshop.class, 5L, LockModeType.PESSIMISTIC_WRITE);
    }

    private void assertDenied(Long id) {
        assertThatThrownBy(() -> scope.readable(id)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> scope.lockForSave(id)).isInstanceOf(ForbiddenException.class);
        verify(locks, never()).lockForRule(id);
    }

    private OperatorContext web(BizRole... roles) {
        return operator("WEB", ALL, roles);
    }

    private OperatorContext operator(String client, Set<Long> permissions, BizRole... roles) {
        Set<BizRole> actual = Set.of(roles);
        Long factory = actual.contains(ADMIN) ? null : 3L;
        Long workshop = actual.contains(WORKSHOP_DIRECTOR) || actual.stream().noneMatch(
                role -> Set.of(ADMIN, PRODUCTION_MANAGER, FACTORY_DIRECTOR).contains(role)) ? 5L : null;
        return new OperatorContext(8L, "operator", "008", "测试人员", factory, workshop, actual, client, permissions);
    }

    private Workshop shop(Long id, Long factoryId) {
        Workshop shop = new Workshop();
        shop.setId(id);
        shop.setFactoryId(factoryId);
        return shop;
    }

    private ReportingLine line(Long shopId) {
        ReportingLine line = new ReportingLine();
        line.setWorkshopId(shopId);
        line.setUserId(2L);
        line.setLeaderId(8L);
        line.setRelationType("TEMP");
        line.setStatus("ENABLED");
        line.setEffectiveFrom(TimeUtil.now().minusHours(1));
        line.setEffectiveTo(TimeUtil.now().plusHours(1));
        return line;
    }
}
