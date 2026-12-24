package com.scxd.gig.security.authentication.user.dto;

import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Comparator;
import java.util.List;

/**
 * 系统管理「账号与授权」列表响应对象，仅用于 POST-/user/all（超级管理员权限）。
 *
 * <p>在基础账号信息之外返回账号当前启用/软删除状态与授权资料，供页面展示状态、
 * 并在打开授权维护时显示和回填该账号已有信息。id 仅供提交维护命令，不在界面展示；
 * 密码不返回。</p>
 */
@Schema(description = "账号管理列表信息")
public record UserAdminDTO(
        @Schema(description = "账号标识，仅用于提交维护命令")
        Long id,
        @Schema(description = "登录账号")
        String username,
        @Schema(description = "邮箱")
        String email,
        @Schema(description = "昵称")
        String nickname,
        @Schema(description = "头像")
        String avatar,
        @Schema(description = "是否启用，false 为停用")
        Boolean enabled,
        @Schema(description = "软删除标记，true 为已停用并删除")
        Boolean deleted,
        @Schema(description = "工号")
        String employeeNo,
        @Schema(description = "展示称呼")
        String displayName,
        @Schema(description = "所属工厂")
        Long factoryId,
        @Schema(description = "所属车间")
        Long workshopId,
        @Schema(description = "可用端 APP/WEB/BOTH")
        String clientScope,
        @Schema(description = "已授权角色标识")
        List<Integer> roleIds,
        @Schema(description = "已授权角色名称")
        List<String> roleNames
) {

    public static UserAdminDTO of(UserInfo userInfo) {
        List<RoleInfo> roles = userInfo.getRoles() == null ? List.of() : userInfo.getRoles().stream()
                .sorted(Comparator.comparing(RoleInfo::getRoleId, Comparator.nullsLast(Integer::compareTo)))
                .toList();
        return new UserAdminDTO(
                userInfo.getId(),
                userInfo.getUsername(),
                userInfo.getEmail(),
                userInfo.getNickname(),
                userInfo.getAvatar(),
                userInfo.getEnabled(),
                userInfo.getDeleted(),
                userInfo.getEmployeeNo(),
                userInfo.getDisplayName(),
                userInfo.getFactoryId(),
                userInfo.getWorkshopId(),
                userInfo.getClientScope(),
                roles.stream().map(RoleInfo::getRoleId).toList(),
                roles.stream().map(RoleInfo::getRoleName).toList()
        );
    }
}
