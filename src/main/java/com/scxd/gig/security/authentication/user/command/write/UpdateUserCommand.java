package com.scxd.gig.security.authentication.user.command.write;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 更新用户命令
 * 
 * @author kevin
 */
public class UpdateUserCommand {

    @NotNull(message = "用户ID不能为空")
    private Long userId;

    @Email(message = "邮箱格式不正确")
    private String email;

    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    @Size(max = 50, message = "昵称长度不能超过50个字符")
    private String nickname;

    private String avatar;

    private Boolean gender;


    public Long getUserId() {
        return userId;
    }


    public String getEmail() {
        return email;
    }


    public String getPhone() {
        return phone;
    }


    public String getNickname() {
        return nickname;
    }


    public String getAvatar() {
        return avatar;
    }


    public Boolean getGender() {
        return gender;
    }

}