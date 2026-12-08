package com.scxd.gig.security.authentication.user.dto;

import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 账号授权与派工候选展示对象。
 * 派工候选只暴露必要信息（标识、工号、称呼、车间、角色），不返回邮箱、头像等无关资料。
 *
 * @param id          账号标识
 * @param username    登录账号
 * @param employeeNo  工号
 * @param displayName 展示称呼
 * @param factoryId   所属工厂
 * @param workshopId  所属车间
 * @param clientScope 可用端
 * @param enabled     是否启用
 * @param roles       授权角色名称
 */
@Schema(description = "账号授权信息")
public record UserAccountDTO(
        @Schema(description = "账号标识")
        Long id,
        @Schema(description = "登录账号")
        String username,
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
        @Schema(description = "是否启用")
        Boolean enabled,
        @Schema(description = "授权角色名称")
        List<String> roles
) {

    public static UserAccountDTO of(UserInfo userInfo) {
        List<String> roles = userInfo.getRoles() == null ? List.of() : userInfo.getRoles().stream()
                .map(RoleInfo::getRoleName)
                .sorted()
                .toList();
        return new UserAccountDTO(
                userInfo.getId(),
                userInfo.getUsername(),
                userInfo.getEmployeeNo(),
                userInfo.displayLabel(),
                userInfo.getFactoryId(),
                userInfo.getWorkshopId(),
                userInfo.getClientScope(),
                userInfo.isEnabled(),
                roles
        );
    }
}
