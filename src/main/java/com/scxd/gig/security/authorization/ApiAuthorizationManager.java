package com.scxd.gig.security.authorization;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.util.AntPathMatcher;

import java.util.Collection;
import java.util.function.Predicate;
import java.util.function.Supplier;

public class ApiAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {

    private final static AuthenticationTrustResolver TRUST_RESOLVER = new AuthenticationTrustResolverImpl();
    private static final AntPathMatcher ANT_PATH_MATCHER = new AntPathMatcher();


    @Override
    public AuthorizationDecision check(Supplier<Authentication> authentication, RequestAuthorizationContext object) {
        return (AuthorizationDecision) this.authorize(authentication, object);
    }

    @Override
    public AuthorizationResult authorize(Supplier<Authentication> authenticationSupplier, RequestAuthorizationContext context) {
        Authentication authentication = authenticationSupplier.get();

        if (null != authentication && authentication.isAuthenticated() && isNotAnonymous(authentication)) {

            Collection<? extends GrantedAuthority> authorities = authentication.getAuthorities();
            if (authorities.stream().anyMatch(predicate(context.getRequest()))) {
                return new AuthorizationDecision(true);
            }
            return new AuthorizationDecision(false);
        }

        return new AuthorizationDecision(false);
    }

    private Predicate<GrantedAuthority> predicate(HttpServletRequest request) {
        return pattern -> ANT_PATH_MATCHER.match(pattern.getAuthority(), String.format("%s-%s", request.getMethod(), request.getRequestURI().replace(request.getContextPath(), "")));
    }

    private boolean isNotAnonymous(Authentication authentication) {
        return !TRUST_RESOLVER.isAnonymous(authentication);
    }
}
