package com.scxd.gig.exception;

/**
 * 权限不足异常。
 * 与未认证区分：账号已认证但无权办理该动作（角色、车间、端范围或数据范围不符），
 * 由全局异常处理转换为 HTTP 403，不可被业务成功码掩盖。
 */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
