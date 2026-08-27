package com.scxd.gig.security.authentication.user.vo;

import lombok.Builder;

import java.util.List;

@Builder
public class UserVo {
    private Long userId;
    private String username;
    private String email;
    private List<Long> permissionCodes;

    public Long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public List<Long> getPermissionCodes() {
        return permissionCodes;
    }
}
