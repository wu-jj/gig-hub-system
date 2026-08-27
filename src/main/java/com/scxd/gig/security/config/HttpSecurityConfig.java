package com.scxd.gig.security.config;

import com.scxd.gig.security.handler.AccessFailedHandler;
import com.scxd.gig.security.handler.Http401AuthenticationEntryPoint;
import com.scxd.gig.security.handler.HttpStatusLogoutSuccessHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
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
                                                   SessionRegistry sessionRegistry) throws Exception {

        http
                .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .ignoringRequestMatchers("/**")
                )
                .httpBasic(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .authenticationEntryPoint(new Http401AuthenticationEntryPoint())
                        .accessDeniedHandler(new AccessFailedHandler()))
                .logout(logout -> logout.permitAll()
                        .logoutUrl("logout")
                        .logoutSuccessUrl("/")
                        .invalidateHttpSession(true)
                        .logoutSuccessHandler(new HttpStatusLogoutSuccessHandler(HttpStatus.OK)))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .maximumSessions(-1)
                        .sessionRegistry(sessionRegistry));
        ;

        configureAuthenticator(http);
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
