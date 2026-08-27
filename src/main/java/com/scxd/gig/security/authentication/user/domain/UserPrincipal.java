package com.scxd.gig.security.authentication.user.domain;

import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.security.core.GrantedAuthority;

import java.util.List;

public record UserPrincipal(
        Long id,
        String username,
        String email,
        List<? extends GrantedAuthority> permissions,
        List<Long> permissionCodes
) implements AuthenticatedPrincipal { //代表已认证用户的身份信息，包含用户的基本身份标识
    @Override
    public String getName() {
        return this.username;
    }
}
