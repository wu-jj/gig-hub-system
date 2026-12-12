package com.scxd.gig.security.config;

import com.scxd.gig.app.server.security.AppDirectorAccess;
import com.scxd.gig.security.handler.AccessFailedHandler;
import com.scxd.gig.security.handler.Http401AuthenticationEntryPoint;
import com.scxd.gig.security.handler.HttpStatusLogoutSuccessHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.AbstractAuthenticationProcessingFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import java.util.List;

@EnableWebSecurity
@Configuration
public class HttpSecurityConfig {

    private static final String[] DEBUG_RBAC_URIS = {
            "/debug/order/create", "/debug/order/publish", "/debug/order/reissue", "/debug/order/accept",
            "/debug/order/feedback", "/debug/order/submit", "/debug/order/claim", "/debug/order/inspect",
            "/debug/order/void", "/debug/order/correction", "/debug/order/query", "/debug/order/detail",
            "/debug/order/candidates", "/debug/inspection/pool"
    };

    private final List<AbstractAuthenticationProcessingFilter> authenticationFilters;
    private final AuthorizationManager<RequestAuthorizationContext> authorizationManager;
    private final SecurityUriPermissionConfig securityUriPermissionConfig;

    public HttpSecurityConfig(List<AbstractAuthenticationProcessingFilter> authenticationFilters,
                              @Autowired(required = false) AuthorizationManager<RequestAuthorizationContext> authorizationManager,
                              SecurityUriPermissionConfig securityUriPermissionConfig) {
        this.authenticationFilters = authenticationFilters;
        this.authorizationManager = authorizationManager;
        this.securityUriPermissionConfig = securityUriPermissionConfig;
    }


    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   SessionRegistry sessionRegistry,
                                                   AppDirectorAccess appDirectorAccess) throws Exception {

        http
                .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .ignoringRequestMatchers("/**")
                )
                .httpBasic(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .authenticationEntryPoint(new Http401AuthenticationEntryPoint())
                        .accessDeniedHandler(new AccessFailedHandler()))
                .logout(logout -> logout.permitAll()
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/")
                        .invalidateHttpSession(true)
                        .logoutSuccessHandler(new HttpStatusLogoutSuccessHandler(HttpStatus.OK)))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .maximumSessions(-1)
                        .sessionRegistry(sessionRegistry));
        ;

        configureAuthenticator(http);
        // App 专用接口必须先匹配具体方法和路径，避免历史白名单中的通配规则跳过校验。
        http.authorizeHttpRequests(registry -> registry
                .requestMatchers(HttpMethod.GET, "/app/workbench/orders/groups", "/app/workbench/orders")
                .access(appDirectorAccess.workbenchAuthorization())
                .requestMatchers(HttpMethod.POST, "/app/debug-orders/dispatch").access(appDirectorAccess.dispatchAuthorization())
                .requestMatchers(HttpMethod.GET, "/app/statistics/debug").access(appDirectorAccess.statisticsAuthorization(true))
                .requestMatchers(HttpMethod.GET, "/app/statistics/repair").access(appDirectorAccess.statisticsAuthorization(false))
                .requestMatchers(HttpMethod.GET, "/app/inspection/history").access(appDirectorAccess.inspectionHistoryAuthorization())
                .requestMatchers("/app", "/app/**").denyAll());
        // 调试主链沿用既有方法和 URI 权限，未认证请求由安全过滤器返回 401。
        http.authorizeHttpRequests(registry -> {
            // 工作流、排班与报表的授权必须先于历史通配规则执行，服务层再按实时岗位收敛数据范围。
            var workflowRoutes = registry.requestMatchers("/workflow/**", "/repair/workflow/**", "/repair/order/**", "/reports/**");
            if (authorizationManager == null) {
                workflowRoutes.denyAll();
            } else {
                workflowRoutes.access(authorizationManager);
            }
            var debugRoutes = registry.requestMatchers(DEBUG_RBAC_URIS);
            if (authorizationManager == null) {
                debugRoutes.denyAll();
            } else {
                debugRoutes.access(authorizationManager);
            }
        });
        http.authorizeHttpRequests(authorizeHttpRequests -> authorizeHttpRequests.requestMatchers(securityUriPermissionConfig.getPublicUris().toArray(new String[0])).permitAll());
        http.authorizeHttpRequests(authorizeHttpRequests -> authorizeHttpRequests.requestMatchers(securityUriPermissionConfig.getAuthenticatedUris().toArray(new String[0])).authenticated());
        http.authorizeHttpRequests(authorizeHttpRequests -> configureAuthorizationManager(authorizeHttpRequests.anyRequest()));

        return http.build();
    }


    public void configureAuthenticator(HttpSecurity http) {
        for (AbstractAuthenticationProcessingFilter authenticationFilter : authenticationFilters) {
            http.addFilterBefore(authenticationFilter, UsernamePasswordAuthenticationFilter.class);
        }
    }

    public void configureAuthorizationManager(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizedUrl registry) {
        if (null != authorizationManager) {
            registry.access(authorizationManager);
        }
    }


}
