package com.scxd.gig.security.authorization;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 使用端标识。
 * 登录与每次业务请求都按端校验账号可用范围：App 专用账号不能办理 Web 受保护业务，反之亦然。
 */
public enum ClientType {

    APP,
    WEB;

    public static final String HEADER = "X-Client-Type";

    private static final String PARAMETER = "client_type";

    /**
     * 当前请求端。缺省按 Web 处理，未知取值同样按 Web 处理并由账号端范围兜底拒绝。
     */
    public static ClientType current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return of(attributes.getRequest());
        }
        return WEB;
    }

    public static ClientType of(HttpServletRequest request) {
        String value = request.getHeader(HEADER);
        if (value == null || value.isBlank()) {
            value = request.getParameter(PARAMETER);
        }
        return of(value);
    }

    public static ClientType of(String value) {
        if (value == null) {
            return WEB;
        }
        String normalized = value.trim().toUpperCase();
        if (APP.name().equals(normalized) || "ANDROID".equals(normalized)) {
            return APP;
        }
        return WEB;
    }
}
