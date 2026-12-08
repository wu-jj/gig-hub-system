package com.scxd.gig.security.handler;



import com.scxd.gig.application.response.Response;
import com.scxd.gig.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class AccessFailedHandler implements AccessDeniedHandler {
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException) throws IOException {
        response.setContentType(new MediaType("application", "json", StandardCharsets.UTF_8).toString());
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication().isAuthenticated()) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.getWriter().write(JsonUtil.writeAsString(Response.forbidden("当前账号无权访问该资源")));
        } else {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.getWriter().write(JsonUtil.writeAsString(Response.notAuthenticated("Not Authenticated.")));
        }
    }
}
