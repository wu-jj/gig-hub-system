package com.scxd.gig.security.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.scxd.gig.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AbstractAuthenticationProcessingFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 账号密码登录过滤器。
 * 同时支持表单参数与 JSON 请求体；端类型由请求头 X-Client-Type 或 client_type 参数给出，
 * 由 {@link PasswordAuthenticationProvider} 校验账号可用端范围。
 */
public class PasswordAuthenticationFilter extends AbstractAuthenticationProcessingFilter {

    private static final PathPatternRequestMatcher DEFAULT_ANT_PATH_REQUEST_MATCHER = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/login");

    private static final String USERNAME_PARAMETER = "username";
    private static final String PASSWORD_PARAMETER = "password";


    public PasswordAuthenticationFilter() {
        super(DEFAULT_ANT_PATH_REQUEST_MATCHER);
    }

    public PasswordAuthenticationFilter(AuthenticationManager authenticationManager) {
        super(DEFAULT_ANT_PATH_REQUEST_MATCHER, authenticationManager);
    }

    @Override
    public Authentication attemptAuthentication(HttpServletRequest request, HttpServletResponse response) throws AuthenticationException{
        Credentials credentials = resolveCredentials(request);
        return getAuthenticationManager().authenticate(new UsernamePasswordAuthenticationToken(credentials.username(), credentials.password()));
    }

    private Credentials resolveCredentials(HttpServletRequest request) {
        String contentType = request.getContentType();
        if (null != contentType && contentType.toLowerCase().startsWith(MediaType.APPLICATION_JSON_VALUE)) {
            return resolveFromJson(request);
        }
        return new Credentials(request.getParameter(USERNAME_PARAMETER), request.getParameter(PASSWORD_PARAMETER));
    }

    private Credentials resolveFromJson(HttpServletRequest request) {
        String body;
        try {
            body = StreamUtils.copyToString(request.getInputStream(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new BadCredentialsException("登录请求体无法读取");
        }
        if (body.isBlank()) {
            throw new BadCredentialsException("登录请求体不能为空");
        }
        try {
            JsonNode root = JsonUtil.readTree(body);
            return new Credentials(textOf(root, USERNAME_PARAMETER), textOf(root, PASSWORD_PARAMETER));
        } catch (IOException e) {
            throw new BadCredentialsException("登录请求体不是合法的 JSON");
        }
    }

    private String textOf(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return (null == node || node.isNull()) ? null : node.asText();
    }

    private record Credentials(String username, String password) {
    }
}
