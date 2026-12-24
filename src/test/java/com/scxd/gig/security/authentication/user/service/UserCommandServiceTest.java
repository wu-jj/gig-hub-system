package com.scxd.gig.security.authentication.user.service;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.command.query.QueryUserCommand;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.dto.UserAdminDTO;
import com.scxd.gig.security.authentication.user.factory.UserInfoFactory;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 账号列表需返回状态与当前授权资料，供系统管理页展示状态与回填授权维护表单。 */
class UserCommandServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final UserCommandService service = new UserCommandService(
            users, mock(UserInfoFactory.class), mock(UserDomainService.class), mock(ApplicationEventPublisher.class));

    @Test
    @DisplayName("账号列表返回启停用状态、组织归属与已授权角色")
    void listReturnsStatusAndAuthority() {
        UserInfo user = user(3L, false, false);
        when(users.findAll(nullable(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(user)));

        var page = service.getUser(new Request<>(new QueryUserCommand(), 1, 10));
        assertThat(page.getContent()).hasSize(1);
        UserAdminDTO dto = page.getContent().get(0);
        assertThat(dto.id()).isEqualTo(3L);
        assertThat(dto.username()).isEqualTo("worker");
        assertThat(dto.enabled()).isFalse();
        assertThat(dto.deleted()).isFalse();
        assertThat(dto.employeeNo()).isEqualTo("E003");
        assertThat(dto.displayName()).isEqualTo("张工");
        assertThat(dto.factoryId()).isEqualTo(1L);
        assertThat(dto.workshopId()).isEqualTo(2L);
        assertThat(dto.clientScope()).isEqualTo("WEB");
        assertThat(dto.roleIds()).containsExactly(10001, 10005);
        assertThat(dto.roleNames()).containsExactly("车间主任", "维修员");
    }

    @Test
    @DisplayName("软删除账号同时保留 enabled 与 deleted 标记，便于区分临时停用与已删除")
    void deletedAccountKeepsBothFlags() {
        UserInfo user = user(5L, true, true);
        when(users.findAll(nullable(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(user)));

        UserAdminDTO dto = service.getUser(new Request<>(new QueryUserCommand(), 1, 10))
                .getContent().get(0);
        assertThat(dto.enabled()).isTrue();
        assertThat(dto.deleted()).isTrue();
    }

    private UserInfo user(Long id, boolean enabled, boolean deleted) {
        var user = mock(UserInfo.class);
        var director = new RoleInfo();
        director.setRoleId(10001);
        director.setRoleName("车间主任");
        var repairman = new RoleInfo();
        repairman.setRoleId(10005);
        repairman.setRoleName("维修员");
        when(user.getId()).thenReturn(id);
        when(user.getUsername()).thenReturn("worker");
        when(user.getEmail()).thenReturn("worker@local.invalid");
        when(user.getNickname()).thenReturn("昵称");
        when(user.getEnabled()).thenReturn(enabled);
        when(user.getDeleted()).thenReturn(deleted);
        when(user.getEmployeeNo()).thenReturn("E003");
        when(user.getDisplayName()).thenReturn("张工");
        when(user.getFactoryId()).thenReturn(1L);
        when(user.getWorkshopId()).thenReturn(2L);
        when(user.getClientScope()).thenReturn("WEB");
        when(user.getRoles()).thenReturn(Set.of(repairman, director));
        return user;
    }
}
