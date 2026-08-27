package com.scxd.gig.security.authentication.user.command.write;

/**
 * 用户登出命令
 *
 * @author water
 */
public class LogoutCommand {
    
    /**
     * Token字符串
     */
    private String token;

    public LogoutCommand(String token) {
        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        this.token = token;
    }

    public String getToken() {
        return token;
    }

}

