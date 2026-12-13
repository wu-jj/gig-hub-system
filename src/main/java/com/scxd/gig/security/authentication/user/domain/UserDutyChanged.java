package com.scxd.gig.security.authentication.user.domain;

/**
 * 账号归属、启用状态或岗位变更。只传递账号标识和归属变化，
 * 业务模块在当前事务内自行复核，不向订阅方复制账号凭据。
 */
public record UserDutyChanged(Long userId, boolean organizationChanged) {
}
