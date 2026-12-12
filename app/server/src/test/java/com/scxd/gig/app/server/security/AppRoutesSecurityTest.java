package com.scxd.gig.app.server.security;

import com.scxd.gig.app.server.debug.controller.AppDebugDispatchController;
import com.scxd.gig.app.server.inspection.controller.InspectionHistoryController;
import com.scxd.gig.app.server.inspection.service.InspectionHistoryService;
import com.scxd.gig.debug.enums.InspectionResult;
import com.scxd.gig.app.server.workbench.controller.WorkbenchController;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Dimensions;
import com.scxd.gig.app.server.statistics.controller.StatisticsController;
import com.scxd.gig.app.server.statistics.service.StatisticsService;
import com.scxd.gig.app.server.workbench.dto.WorkbenchGroupsDTO;
import com.scxd.gig.app.server.workbench.dto.WorkbenchGroupsDTO.DateGroup;
import com.scxd.gig.app.server.workbench.service.WorkbenchService;
import com.scxd.gig.application.request.Request;
import com.scxd.gig.debug.controller.DebugOrderController;
import com.scxd.gig.debug.service.DebugOrderService;
import com.scxd.gig.security.authorization.ApiAuthorizationManager;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.ClientType;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.security.authorization.WorkOrderPermissions;
import com.scxd.gig.security.config.HttpSecurityConfig;
import com.scxd.gig.security.config.SecurityUriPermissionConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {WorkbenchController.class, AppDebugDispatchController.class, DebugOrderController.class, StatisticsController.class,
        InspectionHistoryController.class},
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class, properties = {
        "security.permit.public-uris[0]=/**",
        "security.permit.authenticated-uris[0]=/**"
})
@Import({HttpSecurityConfig.class, SecurityUriPermissionConfig.class, AppDirectorAccess.class, ApiAuthorizationManager.class})
class AppRoutesSecurityTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CurrentOperatorService current;

    @MockitoBean
    private WorkbenchService workbench;

    @MockitoBean
    private DebugOrderService debugService;

    @MockitoBean
    private StatisticsService statistics;

    @MockitoBean
    private InspectionHistoryService history;

    @MockitoBean
    private SessionRegistry sessionRegistry;

    private final Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
            "account", null, List.of(new SimpleGrantedAuthority("**")));

    @Test
    @DisplayName("通配白名单仍不能放行匿名访问、其他岗位或其他请求端")
    void protectsAppRoutesBeforeWildcardAllowLists() throws Exception {
        mvc.perform(get("/app/workbench/orders/groups").header(ClientType.HEADER, "APP"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));

        when(current.resolve(authentication, ClientType.APP)).thenReturn(operator(BizRole.ADMIN, WorkOrderPermissions.WORKSHOP_WORKBENCH));
        mvc.perform(get("/app/workbench/orders/groups").header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));

        mvc.perform(get("/app/workbench/orders/groups").header(ClientType.HEADER, "WEB").session(session()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(workbench, debugService);
    }

    @Test
    @DisplayName("主任具备两类查询权限时可读取，欠缺派发权限时写请求在校验请求体前即被拒绝")
    void enforcesExistingPermissionCodesForEachRoute() throws Exception {
        when(current.resolve(authentication, ClientType.APP)).thenReturn(operator(BizRole.WORKSHOP_DIRECTOR,
                Set.of(100111L, 100207L, 100101L)));
        when(workbench.groups(WorkbenchService.Type.ALL, null, null, null, Dimensions.EMPTY))
                .thenReturn(new WorkbenchGroupsDTO(2, List.of(new DateGroup(LocalDate.of(2026, 12, 11), 2)), 0, 0));

        mvc.perform(get("/app/workbench/orders/groups").header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.groups[0].date").value("2026-12-11"));
        mvc.perform(post("/app/debug-orders/dispatch").header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        verifyNoInteractions(debugService);
    }

    @Test
    @DisplayName("登出销毁原会话，带旧会话标识的调试列表请求统一返回 401")
    void logsOutAndRejectsOldSessionForDebugQuery() throws Exception {
        MockHttpSession active = session();
        String expired = active.getId();

        mvc.perform(post("/logout").session(active)).andExpect(status().isOk());

        assertThat(active.isInvalid()).isTrue();
        mvc.perform(post("/debug/order/query").header(HttpHeaders.AUTHORIZATION, expired)
                        .header(ClientType.HEADER, "APP").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page\":1,\"size\":20}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        mvc.perform(get("/debug/order/query").header(HttpHeaders.AUTHORIZATION, expired))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(debugService);
    }

    @Test
    @DisplayName("合法调试员可查调试单，已认证且无该 URI 权限的请求返回 403")
    void preservesDebugQueryPermission() throws Exception {
        Authentication debugger = UsernamePasswordAuthenticationToken.authenticated("debugger", null,
                List.of(new SimpleGrantedAuthority("POST-/debug/order/query")));
        Authentication unauthorized = UsernamePasswordAuthenticationToken.authenticated("repairer", null,
                List.of(new SimpleGrantedAuthority("POST-/repair/order/query")));
        when(debugService.query(new Request<>(null, 1, 20))).thenReturn(Page.empty());

        mvc.perform(post("/debug/order/query").session(session(debugger)).header(ClientType.HEADER, "APP")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"page\":1,\"size\":20}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        mvc.perform(post("/debug/order/query").session(session(unauthorized)).header(ClientType.HEADER, "APP")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"page\":1,\"size\":20}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @DisplayName("统计仅允许 App 端具备相应工单列表权限的业务岗位")
    void protectsStatistics() throws Exception {
        mvc.perform(get("/app/statistics/debug").header(ClientType.HEADER, "APP"))
                .andExpect(status().isUnauthorized());
        when(current.resolve(authentication, ClientType.APP)).thenReturn(operator(BizRole.INSPECTOR, Set.of(100111L)));
        mvc.perform(get("/app/statistics/debug").header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isForbidden());
        when(current.resolve(authentication, ClientType.APP)).thenReturn(operator(BizRole.DEBUGGER, Set.of(100111L, 100207L)));
        mvc.perform(get("/app/statistics/repair").header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/app/statistics/debug").header(ClientType.HEADER, "WEB").session(session()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/app/statistics/debug").header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("检验历史仅向具备查询权限的 App 检验员开放")
    void protectsInspectionHistory() throws Exception {
        String path = "/app/inspection/history";

        mvc.perform(get(path).header(ClientType.HEADER, "APP"))
                .andExpect(status().isUnauthorized());
        when(current.resolve(authentication, ClientType.APP)).thenReturn(operator(BizRole.WORKSHOP_DIRECTOR, Set.of(100111L)));
        mvc.perform(get(path).header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isForbidden());
        when(current.resolve(authentication, ClientType.APP)).thenReturn(operator(BizRole.INSPECTOR, Set.of()));
        mvc.perform(get(path).header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isForbidden());
        mvc.perform(get(path).header(ClientType.HEADER, "WEB").session(session()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(history);

        when(current.resolve(authentication, ClientType.APP)).thenReturn(operator(BizRole.INSPECTOR, Set.of(100111L)));
        when(history.query(InspectionResult.UNQUALIFIED, 1, 20)).thenReturn(Page.empty());
        mvc.perform(get(path).param("result", "UNQUALIFIED").header(ClientType.HEADER, "APP").session(session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));
    }

    private MockHttpSession session() {
        return session(authentication);
    }

    private MockHttpSession session(Authentication activeAuthentication) {
        MockHttpSession result = new MockHttpSession();
        result.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(activeAuthentication));
        return result;
    }

    private OperatorContext operator(BizRole role, Set<Long> permissions) {
        return new OperatorContext(1L, "operator", null, null, 2L, 27L, Set.of(role), "APP", permissions);
    }
}
