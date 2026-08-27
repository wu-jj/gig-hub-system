package com.scxd.gig.security.handler;


import com.scxd.gig.application.response.Response;
import com.scxd.gig.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Slf4j
public class AuthenticationFailHandler implements AuthenticationFailureHandler {

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) throws IOException {
        response.setContentType(new MediaType("application", "json", StandardCharsets.UTF_8).toString());
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        String message = exception.getMessage();
        log.error("Authentication failed: {}", message);
        Response<String> content = Response.notAuthenticated("登录失败，请检查用户名或密码！");
        response.getWriter().write(JsonUtil.writeAsString(content));
    }
}
