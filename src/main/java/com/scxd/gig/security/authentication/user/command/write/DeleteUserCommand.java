package com.scxd.gig.security.authentication.user.command.write;

import jakarta.validation.constraints.NotNull;

/**
 * 删除用户命令
 * 
 * @author kevin
 */
public class DeleteUserCommand {

    @NotNull(message = "用户ID不能为空")
    private Long userId;

    public Long getUserId() {
        return userId;
    }

}