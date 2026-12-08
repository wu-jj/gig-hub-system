package com.scxd.gig.notification.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 待办状态。
 * 由任务状态更新：业务办结置 DONE，被他人领取或单据作废置 INVALID，失效保留来源便于追溯。
 */
public enum TodoStatus {

    PENDING,
    DONE,
    INVALID;

    public static TodoStatus of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        for (TodoStatus status : values()) {
            if (status.name().equalsIgnoreCase(normalized)) {
                return status;
            }
        }
        throw new ServiceException(String.format("未知的待办状态【%s】", value));
    }
}
