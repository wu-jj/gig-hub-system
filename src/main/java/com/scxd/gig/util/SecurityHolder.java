package com.scxd.gig.util;

import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;

public class SecurityHolder {

    private SecurityHolder() {}

    public static Long currentUserId() {
        return  ((UserPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).id();
    }

    public static String currentUsername() {
        return  ((UserPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).username();
    }
}
