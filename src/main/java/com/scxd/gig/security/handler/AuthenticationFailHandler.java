package com.scxd.gig.security.handler;


import com.scxd.gig.application.response.Response;
import com.scxd.gig.security.web.ClientScopeAuthenticationException;
import com.scxd.gig.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Slf4j
public class AuthenticationFailHandler implements AuthenticationFailureHandler {

    private static final String GENERIC_MESSAGE = "登录失败，请检查用户名或密码！";

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) throws IOException {
        response.setContentType(new MediaType("application", "json", StandardCharsets.UTF_8).toString());
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        log.error("Authentication failed: {}", exception.getMessage());
        // 凭据类失败统一返回通用提示，避免暴露账号是否存在；端范围与停用属于可明确告知的原因。
        String message = (exception instanceof ClientScopeAuthenticationException || exception instanceof DisabledException)
                ? exception.getMessage()
                : GENERIC_MESSAGE;
        Response<String> content = Response.notAuthenticated(message);
        response.getWriter().write(JsonUtil.writeAsString(content));
    }
}
