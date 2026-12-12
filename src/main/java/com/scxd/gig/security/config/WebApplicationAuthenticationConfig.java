package com.scxd.gig.security.config;


import com.scxd.gig.security.authorization.ApiAuthorizationManager;
import com.scxd.gig.security.authentication.user.service.LoginProfileService;
import com.scxd.gig.security.handler.AuthenticationFailHandler;
import com.scxd.gig.security.handler.AuthenticationSuccessHandler;
import com.scxd.gig.security.service.WebUserDetailsService;
import com.scxd.gig.security.web.PasswordAuthenticationFilter;
import com.scxd.gig.security.web.PasswordAuthenticationProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import java.util.Collections;

@Configuration
public class WebApplicationAuthenticationConfig {

    private final WebUserDetailsService webUserDetailsService;

    private final HttpSessionSecurityContextRepository httpSessionSecurityContextRepository;

    private final PasswordEncoder passwordEncoder;

    private final LoginProfileService loginProfileService;

    public WebApplicationAuthenticationConfig(@Qualifier("webUserDetailsService") WebUserDetailsService webUserDetailsService,
                                              HttpSessionSecurityContextRepository httpSessionSecurityContextRepository,
                                              PasswordEncoder passwordEncoder,
                                              LoginProfileService loginProfileService) {
        this.webUserDetailsService = webUserDetailsService;
        this.httpSessionSecurityContextRepository = httpSessionSecurityContextRepository;
        this.passwordEncoder = passwordEncoder;
        this.loginProfileService = loginProfileService;
    }





    @Bean
    public AuthorizationManager<RequestAuthorizationContext> authorizationManager() {
        return new ApiAuthorizationManager();
    }

    @Bean
    public AuthenticationFailHandler authenticationFailHandler() {
        return new AuthenticationFailHandler();
    }

    @Bean
    public AuthenticationSuccessHandler authenticationSuccessHandler() {
        return new AuthenticationSuccessHandler(loginProfileService);
    }

    @Bean
    public PasswordAuthenticationFilter passwordAuthenticationFilter() {
        PasswordAuthenticationFilter passwordAuthenticationFilter = new PasswordAuthenticationFilter(passwordAuthenticationManager());
        passwordAuthenticationFilter.setAuthenticationSuccessHandler(authenticationSuccessHandler());
        passwordAuthenticationFilter.setAuthenticationFailureHandler(authenticationFailHandler());
        passwordAuthenticationFilter.setSecurityContextRepository(httpSessionSecurityContextRepository);
        return passwordAuthenticationFilter;
    }

    @Bean
    public PasswordAuthenticationProvider passwordAuthenticationProvider() {
        PasswordAuthenticationProvider passwordAuthenticationProvider = new PasswordAuthenticationProvider(webUserDetailsService, passwordEncoder);
        passwordAuthenticationProvider.setHideUserNotFoundExceptions(true);
        return passwordAuthenticationProvider;
    }

    @Bean
    public AuthenticationManager passwordAuthenticationManager() {
        return new ProviderManager(Collections.singletonList(passwordAuthenticationProvider()));
    }
}
