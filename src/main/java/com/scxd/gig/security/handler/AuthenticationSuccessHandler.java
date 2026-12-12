package com.scxd.gig.security.handler;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import com.scxd.gig.security.authentication.user.service.LoginProfileService;
import com.scxd.gig.security.authentication.user.vo.UserVo;
import com.scxd.gig.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.AllArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** 登录完成后向当前客户端返回本人资料，沿用认证已经建立的会话。 */
@AllArgsConstructor
public class AuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private final LoginProfileService loginProfileService;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
        response.setContentType(new MediaType("application", "json", StandardCharsets.UTF_8).toString());
        HttpSession session = request.getSession(false);
        UserVo profile = loginProfileService.profile(userPrincipal, session == null ? null : session.getMaxInactiveInterval());
        response.getWriter().write(JsonUtil.writeAsString(Response.success(profile)));
    }
}
