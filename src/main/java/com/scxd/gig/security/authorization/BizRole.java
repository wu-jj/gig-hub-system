package com.scxd.gig.security.authorization;

/**
 * 业务角色。
 * 与 role 表种子数据一一对应，优先按 roleId 匹配，名称仅作兜底与展示。
 */
public enum BizRole {

    ADMIN(10000, "超级管理员"),
    WORKSHOP_DIRECTOR(10001, "车间主任"),
    REPAIR_SUPERVISOR(10002, "维修主管"),
    DEBUGGER(10003, "调试员"),
    INSPECTOR(10004, "检验员"),
    REPAIRER(10005, "维修员"),
    PRODUCTION_MANAGER(10006, "生产经理"),
    FACTORY_DIRECTOR(10007, "厂长");

    private final int roleId;
    private final String roleName;

    BizRole(int roleId, String roleName) {
        this.roleId = roleId;
        this.roleName = roleName;
    }

    public int getRoleId() {
        return roleId;
    }

    public String getRoleName() {
        return roleName;
    }

    public static BizRole of(Integer roleId, String roleName) {
        for (BizRole role : values()) {
            if (role.roleId == (roleId == null ? -1 : roleId)) {
                return role;
            }
        }
        for (BizRole role : values()) {
            if (role.roleName.equals(roleName)) {
                return role;
            }
        }
        return null;
    }
}
