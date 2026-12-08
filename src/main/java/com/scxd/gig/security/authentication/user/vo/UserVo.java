package com.scxd.gig.security.authentication.user.vo;

import lombok.Builder;

import java.util.List;

/**
 * 登录成功后返回的账号信息。
 * 端侧据此决定可展示的菜单与可办理的动作；真正的权限判定仍在服务端每次请求时重新校验。
 */
@Builder
public class UserVo {
    private Long userId;
    private String username;
    private String email;
    private String employeeNo;
    private String displayName;
    private Long factoryId;
    private Long workshopId;
    private String clientScope;
    private List<String> roles;
    private List<Long> permissionCodes;
    private Integer sessionTimeoutSeconds;

    public Long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public String getEmployeeNo() {
        return employeeNo;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Long getFactoryId() {
        return factoryId;
    }

    public Long getWorkshopId() {
        return workshopId;
    }

    public String getClientScope() {
        return clientScope;
    }

    public List<String> getRoles() {
        return roles;
    }

    public List<Long> getPermissionCodes() {
        return permissionCodes;
    }

    public Integer getSessionTimeoutSeconds() {
        return sessionTimeoutSeconds;
    }
}
