package com.scxd.gig.application.response;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public record Response<T>(
        int code,
        String message,
        T data
) {


    public static <T> Response<T> success() {
        return new Response<>(200, "请求成功", null);
    }

    public static <T> Response<T> success(T data) {
        return new Response<>(200, "请求成功", data);
    }

    public static <T> Response<T> failed(String message) {
        return new Response<>(400, message, null);
    }

    public static <T> Response<T> warning(String message, int code) {
        return new Response<>(code, message, null);
    }


    public static <T> Response<T> forbidden() {
        return new Response<>(403, "", null);
    }

    /**
     * 已认证但无权办理该动作。HTTP 状态码同样为 403，不可被业务成功码掩盖。
     */
    public static <T> Response<T> forbidden(String message) {
        return new Response<>(403, message, null);
    }

    /**
     * 业务状态或版本冲突，前端据此刷新当前单据后重试。
     */
    public static <T> Response<T> conflict(String message) {
        return new Response<>(409, message, null);
    }

    public static <T> Response<T> notAuthenticated(String message) {
        return new Response<>(401, message, null);
    }

    public static ResponseEntity<byte[]> getResponseEntity(byte[] bytes, String fileName) throws UnsupportedEncodingException {
        String name = URLEncoder.encode(fileName, StandardCharsets.UTF_8.displayName()).replace("+", "%20");
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + name);
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.setContentLength(bytes.length);
        return new ResponseEntity<>(bytes, headers, HttpStatus.OK);
    }

}
