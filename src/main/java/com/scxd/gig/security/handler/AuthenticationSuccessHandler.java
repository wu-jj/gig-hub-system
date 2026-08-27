package com.scxd.gig.security.handler;


import com.scxd.gig.application.response.Response;
import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import com.scxd.gig.security.authentication.user.vo.UserVo;
import com.scxd.gig.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;


@AllArgsConstructor
public class AuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {


    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException {
        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
        response.setContentType(new MediaType("application", "json", StandardCharsets.UTF_8).toString());
        UserVo apiClient = UserVo.builder()
                .email(userPrincipal.email())
                .username(userPrincipal.username())
                .userId(userPrincipal.id())
                .permissionCodes(userPrincipal.permissionCodes())
                .build();
        String result = JsonUtil.writeAsString(Response.success(apiClient));
        response.getWriter().write(result);
    }
}
