package com.scxd.gig.security.authorization;

import com.scxd.gig.util.JsonUtil;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 当前操作者上下文。
 * 每次业务读写都重新从数据库加载，不使用登录时的快照，
 * 因此账号停用、角色收回或车间变更后，旧会话无法继续办理动作。
 *
 * @param userId      账号标识
 * @param username    登录账号
 * @param employeeNo  工号
 * @param displayName 展示称呼
 * @param factoryId   所属工厂
 * @param workshopId  所属车间
 * @param roles       有效业务角色
 * @param clientType  当前请求端（APP/WEB）
 * @param permissionCodes 有效授权编号
 */
public record OperatorContext(
        Long userId,
        String username,
        String employeeNo,
        String displayName,
        Long factoryId,
        Long workshopId,
        Set<BizRole> roles,
        String clientType,
        Set<Long> permissionCodes
) {

    public boolean isAdmin() {
        return roles.contains(BizRole.ADMIN);
    }

    public boolean has(BizRole role) {
        return roles.contains(role);
    }

    /** 检查组合动作所需的每项有效权限。 */
    public boolean hasPermissions(Set<Long> required) {
        return permissionCodes.containsAll(required);
    }

    public boolean hasAny(BizRole... candidates) {
        for (BizRole candidate : candidates) {
            if (roles.contains(candidate)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 操作时身份快照：后续改名或换岗不覆盖已提交记录中的快照。
     */
    public String snapshot() {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("userId", userId);
        snapshot.put("name", displayName);
        snapshot.put("employeeNo", employeeNo);
        snapshot.put("roles", roles.stream().map(BizRole::getRoleName).collect(Collectors.toList()));
        snapshot.put("factoryId", factoryId);
        snapshot.put("workshopId", workshopId);
        return JsonUtil.writeAsString(snapshot);
    }

    /**
     * 列表与详情中展示的称呼。
     */
    public String displayLabel() {
        return displayName == null ? username : displayName;
    }
}
