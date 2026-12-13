package com.scxd.gig.security.authentication.user.service;

import com.scxd.gig.organization.entity.Factory;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.repository.FactoryRepository;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.handler.AuthenticationSuccessHandler;
import com.scxd.gig.util.JsonUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** 登录组织名称仅来自本人绑定的标识，客户端不能通过参数选择其他组织。 */
class LoginProfileServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final FactoryRepository factories = mock(FactoryRepository.class);
    private final WorkshopRepository workshops = mock(WorkshopRepository.class);
    private final LoginProfileService service = new LoginProfileService(users, factories, workshops);
    private final UserPrincipal principal = new UserPrincipal(8L, "worker", null, List.of(), List.of(100111L));

    @Test
    @DisplayName("本人无需组织查询权限即可收到绑定名称，登录权限和会话期限原样保留")
    void loginResponse() throws IOException {
        bind(1L);
        var request = new MockHttpServletRequest();
        request.addParameter("factoryId", "77");
        request.addParameter("workshopId", "88");
        request.getSession().setMaxInactiveInterval(3600);
        var response = new MockHttpServletResponse();
        new AuthenticationSuccessHandler(service).onAuthenticationSuccess(request, response,
                UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        var data = JsonUtil.readTree(response.getContentAsString()).path("data");
        assertThat(data.path("factoryName").asText()).isEqualTo("一厂");
        assertThat(data.path("workshopName").asText()).isEqualTo("甲车间");
        assertThat(data.path("permissionCodes").toString()).isEqualTo("[100111]");
        assertThat(data.path("sessionTimeoutSeconds").asInt()).isEqualTo(3600);
        verify(users).findById(8L);
        verify(factories).findById(1L);
        verify(workshops).findById(2L);
        verifyNoMoreInteractions(users, factories, workshops);
    }

    @Test
    @DisplayName("绑定车间不属于本人所在工厂时隐藏车间名称，不更改原账号标识")
    void mismatchedWorkshop() {
        bind(3L);
        var profile = service.profile(principal, null);
        assertThat(profile.getFactoryName()).isEqualTo("一厂");
        assertThat(profile.getWorkshopId()).isEqualTo(2L);
        assertThat(profile.getWorkshopName()).isNull();
    }

    @Test
    @DisplayName("账号未绑定组织时不读取组织资料，不补充权限")
    void unbound() {
        when(users.findById(8L)).thenReturn(Optional.of(new UserInfo()));
        var profile = service.profile(principal, null);
        assertThat(profile.getFactoryName()).isNull();
        assertThat(profile.getWorkshopName()).isNull();
        assertThat(profile.getPermissionCodes()).containsExactlyElementsOf(principal.permissionCodes());
        verifyNoInteractions(factories, workshops);
    }

    private void bind(Long workshopFactoryId) {
        var user = mock(UserInfo.class);
        when(user.getFactoryId()).thenReturn(1L);
        when(user.getWorkshopId()).thenReturn(2L);
        when(users.findById(8L)).thenReturn(Optional.of(user));
        var factory = new Factory();
        factory.setId(1L);
        factory.setName("一厂");
        when(factories.findById(1L)).thenReturn(Optional.of(factory));
        var workshop = new Workshop();
        workshop.setId(2L);
        workshop.setName("甲车间");
        workshop.setFactoryId(workshopFactoryId);
        when(workshops.findById(2L)).thenReturn(Optional.of(workshop));
    }
}
