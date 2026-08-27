package com.scxd.gig.security.web;

import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;

public class AuthenticationFactory {

    private AuthenticationFactory() {
    }

    public static Authentication createAuthentication(Authentication authentication, UserDetails user) {
        UserInfo userInfo = (UserInfo) user;
        UserPrincipal userPrincipal = new UserPrincipal(userInfo.getId(),
                userInfo.getUsername(),
                userInfo.getEmail(),
                userInfo.getAuthorities(),
                userInfo.getAuthorityCodes(userInfo.getRoles())
        );
        UsernamePasswordAuthenticationToken result = UsernamePasswordAuthenticationToken.authenticated(userPrincipal, authentication.getCredentials(), user.getAuthorities());
        result.setDetails(authentication.getDetails());
        return result;
    }


}
