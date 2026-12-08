package com.scxd.gig.security.web;

import org.springframework.security.core.AuthenticationException;

/**
 * 账号可用端不匹配。
 * 登录时按请求头 X-Client-Type（或 client_type 参数）判定端，
 * App 专用账号不能在 Web 登录，反之亦然。
 */
public class ClientScopeAuthenticationException extends AuthenticationException {

    public ClientScopeAuthenticationException(String message) {
        super(message);
    }
}
