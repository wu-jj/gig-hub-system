package com.scxd.gig.security.handler;


import com.scxd.gig.application.response.Response;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.domain.UserPrincipal;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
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
import java.util.List;


@AllArgsConstructor
public class AuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private final UserRepository userRepository;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException {
        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
        response.setContentType(new MediaType("application", "json", StandardCharsets.UTF_8).toString());
        UserInfo user = userRepository.findById(userPrincipal.id()).orElse(null);
        HttpSession session = request.getSession(false);
        UserVo apiClient = UserVo.builder()
                .userId(userPrincipal.id())
                .username(userPrincipal.username())
                .email(userPrincipal.email())
                .employeeNo(null == user ? null : user.getEmployeeNo())
                .displayName(null == user ? null : user.displayLabel())
                .factoryId(null == user ? null : user.getFactoryId())
                .workshopId(null == user ? null : user.getWorkshopId())
                .clientScope(null == user ? null : user.getClientScope())
                .roles(rolesOf(user))
                .permissionCodes(userPrincipal.permissionCodes())
                .sessionTimeoutSeconds(null == session ? null : session.getMaxInactiveInterval())
                .build();
        String result = JsonUtil.writeAsString(Response.success(apiClient));
        response.getWriter().write(result);
    }

    private List<String> rolesOf(UserInfo user) {
        if (null == user || null == user.getRoles()) {
            return List.of();
        }
        return user.getRoles().stream().map(RoleInfo::getRoleName).toList();
    }
}
