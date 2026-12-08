package com.scxd.gig.security.authentication.user.command.write;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 账号授权维护命令。
 * 仅超级管理员可用，用于维护工号、展示称呼、工厂/车间归属、可用端、业务角色与启停用。
 *
 * <p>字段为 null 表示保持原值；roleIds 传空集合视为非法（至少保留一个业务角色）。
 * 派工类业务角色必须归属明确车间，否则拒绝。</p>
 *
 * @param userId      账号标识
 * @param employeeNo  工号，工厂内唯一
 * @param displayName 展示称呼（职务编号或姓名）
 * @param factoryId   所属工厂；传车间时以车间所属工厂为准
 * @param workshopId  所属车间，业务岗位必填
 * @param clientScope 可用端 APP/WEB/BOTH
 * @param roleIds     授权角色标识集合
 * @param enabled     启用状态，null 表示保持原值
 */
@Schema(description = "账号授权维护")
public record UpdateUserAuthorityCommand(
        @Schema(description = "账号标识")
        @NotNull(message = "账号标识不能为空")
        Long userId,
        @Schema(description = "工号，工厂内唯一")
        @Size(max = 32, message = "工号长度不能超过32个字符")
        String employeeNo,
        @Schema(description = "展示称呼（职务编号或姓名）")
        @Size(max = 64, message = "展示称呼长度不能超过64个字符")
        String displayName,
        @Schema(description = "所属工厂；传车间时以车间所属工厂为准")
        Long factoryId,
        @Schema(description = "所属车间，业务岗位必填")
        Long workshopId,
        @Schema(description = "可用端 APP/WEB/BOTH")
        @Size(max = 16, message = "可用端长度不能超过16个字符")
        String clientScope,
        @Schema(description = "授权角色标识集合")
        List<Integer> roleIds,
        @Schema(description = "启用状态，缺省保持原值")
        Boolean enabled
) {
}
