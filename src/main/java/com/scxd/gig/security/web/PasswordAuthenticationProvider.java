package com.scxd.gig.security.web;

import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authorization.ClientType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.AbstractUserDetailsAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

@Slf4j
public class PasswordAuthenticationProvider extends AbstractUserDetailsAuthenticationProvider {

    private final UserDetailsService userDetailsService;

    private final PasswordEncoder passwordEncoder;

    public PasswordAuthenticationProvider(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        this.userDetailsService = userDetailsService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    protected void additionalAuthenticationChecks(UserDetails userDetails, UsernamePasswordAuthenticationToken authentication) throws AuthenticationException {
        if (null == authentication.getCredentials()) {
            throw new BadCredentialsException("密码不允许为空！");
        }
        String password = authentication.getCredentials().toString();
        if (!this.passwordEncoder.matches(password, userDetails.getPassword())) {
            throw new BadCredentialsException("密码不正确！");
        }
        if (userDetails instanceof UserInfo userInfo && !userInfo.allowsClient(ClientType.current())) {
            log.warn("账号 {} 无 {} 端使用权限", userInfo.getUsername(), ClientType.current());
            throw new ClientScopeAuthenticationException("当前账号无该端使用权限，请使用正确的端登录");
        }
    }

    @Override
    protected UserDetails retrieveUser(String username, UsernamePasswordAuthenticationToken authentication) throws AuthenticationException {
        UserDetails loadedUser = this.userDetailsService.loadUserByUsername(username);
        if (null == loadedUser) {
            log.error("trying to login user: {}", username);
            throw new UsernameNotFoundException("该用户不存在，请检查账号是否正确！");
        }
        return loadedUser;
    }

    @Override
    protected Authentication createSuccessAuthentication(Object principal, Authentication authentication, UserDetails user) {
        return AuthenticationFactory.createAuthentication(authentication, user);
    }
}
