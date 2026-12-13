package com.scxd.gig.report.service;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.report.dto.ReportWorkshopDTO;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.scxd.gig.security.authorization.BizRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 报表独立权限矩阵。组织范围、查询、原单详情和导出权限缺一不可。 */
class ReportAccessServiceTest {
    private static final Set<Long> ALL = Set.of(100601L, 100602L, 100603L, 100112L, 100208L, 100307L);
    private static final List<String> DOMAINS = List.of("DEBUG", "REPAIR", "PURCHASE");
    private final CurrentOperatorService operators = mock(CurrentOperatorService.class);
    private final WorkshopRepository shops = mock(WorkshopRepository.class);
    private final ReportAccessService access = new ReportAccessService(operators, shops);
    private final Workshop home = workshop(5L, 1L);
    private final Workshop other = workshop(6L, 1L);
    private final Workshop remote = workshop(7L, 2L);
    private final Workshop stopped = workshop(8L, 1L);

    @BeforeEach
    void setUp() {
        stopped.setStatus(AssetStatus.DISABLED);
        when(shops.findAll()).thenReturn(List.of(remote, stopped, home, other));
        when(shops.findByFactoryIdAndStatusOrderByIdAsc(1L, AssetStatus.ENABLED)).thenReturn(List.of(home, other));
        when(shops.findById(5L)).thenReturn(Optional.of(home));
        when(shops.findById(7L)).thenReturn(Optional.of(remote));
        when(shops.findById(8L)).thenReturn(Optional.of(stopped));
    }

    @Test
    @DisplayName("未绑定工厂的系统管理员可选所有启用车间，选择单个车间后生成范围不得扩大")
    void globalAdministrator() {
        operator(null, null, "WEB", ALL, ADMIN);
        assertThat(access.workshops()).extracting(ReportWorkshopDTO::id).containsExactly(5L, 6L, 7L);
        for (String domain : DOMAINS) {
            var scope = access.resolve(domain, null, true);
            assertThat(scope.owner()).isEqualTo(9L);
            assertThat(scope.ids()).containsExactlyInAnyOrder(5L, 6L, 7L);
            assertThat(scope.label()).isEqualTo("车间5（#5）、车间6（#6）、车间7（#7）");
            assertThat(access.resolve(domain, 7L, false).ids()).containsExactly(7L);
            assertThat(access.resolve(domain, 7L, true).ids()).containsExactly(7L);
            denied(domain, 8L);
            denied(domain, 99L);
        }
    }

    @Test
    @DisplayName("绑定工厂的管理员可看同厂多个车间，不能跨厂或退回默认全厂范围")
    void factoryAdministrator() {
        operator(1L, 5L, "WEB", ALL, ADMIN);
        assertThat(access.workshops()).extracting(ReportWorkshopDTO::id).containsExactly(5L, 6L);
        for (String domain : DOMAINS) {
            assertThat(access.resolve(domain, null, false).ids()).containsExactlyInAnyOrder(5L, 6L);
            assertThat(access.resolve(domain, 6L, true).ids()).containsExactly(6L);
            denied(domain, 7L);
            denied(domain, 8L);
        }
        verify(shops, never()).findAll();
    }

    @Test
    @DisplayName("主任只有本车间三个领域，兼任上级岗位不能扩大查询和导出范围")
    void director() {
        operator(1L, 5L, "WEB", ALL, WORKSHOP_DIRECTOR, FACTORY_DIRECTOR, PRODUCTION_MANAGER);
        assertThat(access.workshops()).containsExactly(ReportWorkshopDTO.of(home));
        for (String domain : DOMAINS) {
            assertThat(access.resolve(domain, null, false).ids()).containsExactly(5L);
            assertThat(access.resolve(domain, 5L, true).ids()).containsExactly(5L);
            denied(domain, 6L);
            denied(domain, 7L);
        }
    }

    @Test
    @DisplayName("维修主管即使具有调试权限码也不能查看或导出调试数据")
    void supervisor() {
        operator(1L, 5L, "WEB", ALL, REPAIR_SUPERVISOR);
        assertThat(access.workshops()).containsExactly(ReportWorkshopDTO.of(home));
        denied("DEBUG", null);
        for (String domain : List.of("REPAIR", "PURCHASE")) {
            assertThat(access.resolve(domain, 5L, false).ids()).containsExactly(5L);
            assertThat(access.resolve(domain, null, true).ids()).containsExactly(5L);
            denied(domain, 6L);
        }
    }

    @Test
    @DisplayName("普通员工、生产经理、厂长以及 App 登录均不能凭权限码进入 Web 报表")
    void nonReportingRolesAndClient() {
        for (BizRole role : List.of(REPAIRER, DEBUGGER, INSPECTOR, PRODUCTION_MANAGER, FACTORY_DIRECTOR)) {
            operator(1L, 5L, "WEB", ALL, role);
            deniedAll();
        }
        operator(null, null, "APP", ALL, ADMIN);
        deniedAll();
        verifyNoInteractions(shops);
    }

    @Test
    @DisplayName("车间归属缺失、停用、已跨厂或不存在时不得生成任何数据范围")
    void staleWorkshop() {
        operator(null, 5L, "WEB", ALL, WORKSHOP_DIRECTOR);
        deniedAll();
        operator(1L, null, "WEB", ALL, REPAIR_SUPERVISOR);
        deniedAll();
        for (long id : List.of(7L, 8L, 99L)) {
            operator(1L, id, "WEB", ALL, WORKSHOP_DIRECTOR);
            assertThat(access.workshops()).isEmpty();
            for (String domain : DOMAINS) {
                denied(domain, null);
                denied(domain, 5L);
            }
        }
    }

    @Test
    @DisplayName("报表码与原单详情码均逐域校验，维修和采购共用报表码但不共用详情权限")
    void independentPermissions() {
        for (String domain : DOMAINS) {
            long report = domain.equals("DEBUG") ? 100601L : 100602L;
            long detail = switch (domain) {
                case "DEBUG" -> 100112L;
                case "REPAIR" -> 100208L;
                default -> 100307L;
            };
            for (long missing : List.of(report, detail)) {
                var permissions = new HashSet<>(ALL);
                permissions.remove(missing);
                operator(1L, 5L, "WEB", permissions, ADMIN);
                denied(domain, 5L);
            }
            operator(1L, 5L, "WEB", Set.of(report, detail), WORKSHOP_DIRECTOR);
            assertThat(access.workshops()).hasSize(1);
            assertThat(access.resolve(domain, null, false).ids()).containsExactly(5L);
            assertThatThrownBy(() -> access.resolve(domain, null, true)).isInstanceOf(ForbiddenException.class);
            for (String otherDomain : DOMAINS) {
                if (!otherDomain.equals(domain)) denied(otherDomain, null);
            }
        }
        operator(1L, 5L, "WEB", Set.of(100603L), ADMIN);
        deniedAll();
    }

    private void deniedAll() {
        assertThatThrownBy(access::workshops).isInstanceOf(ForbiddenException.class);
        for (String domain : DOMAINS) denied(domain, null);
    }

    private void denied(String domain, Long workshopId) {
        assertThatThrownBy(() -> access.resolve(domain, workshopId, false)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> access.resolve(domain, workshopId, true)).isInstanceOf(ForbiddenException.class);
    }

    private void operator(Long factory, Long shop, String client, Set<Long> permissions, BizRole... roles) {
        when(operators.current()).thenReturn(new OperatorContext(9L, "reader", "09", "报表人员",
                factory, shop, Set.of(roles), client, Set.copyOf(permissions)));
    }

    private static Workshop workshop(Long id, Long factory) {
        Workshop shop = new Workshop();
        shop.setId(id);
        shop.setName("车间" + id);
        shop.setFactoryId(factory);
        return shop;
    }
}
