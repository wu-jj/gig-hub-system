package com.scxd.gig.notification.enums;

/**
 * 安卓推送受理状态。
 * 推送与站内消息分开记录：推送失败不影响业务结果，站内消息与待办仍可查询。
 */
public enum PushStatus {

    PENDING,
    ACCEPTED,
    FAILED
}
