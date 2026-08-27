package com.scxd.gig.security.authentication.user.command.query;


/**
 * 查询用户命令
 *
 * @author kevin
 */
public class QueryUserCommand {

    private String username;
    private String email;
    private String phone;
    private String nickname;
    private Boolean gender;
    private Boolean enabled;

    public String getUsername() {
        return username;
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

    public Boolean getGender() {
        return gender;
    }

    public Boolean getEnabled() {
        return enabled;
    }
}