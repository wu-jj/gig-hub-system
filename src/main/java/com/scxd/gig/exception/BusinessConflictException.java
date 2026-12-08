package com.scxd.gig.exception;

/**
 * 业务状态或版本冲突异常。
 * 用于重复请求内容不一致、记录版本过期、互斥动作已被他人抢先等场景，
 * 由全局异常处理转换为可识别的冲突码，前端据此刷新当前状态。
 */
public class BusinessConflictException extends RuntimeException {

    public BusinessConflictException(String message) {
        super(message);
    }
}
