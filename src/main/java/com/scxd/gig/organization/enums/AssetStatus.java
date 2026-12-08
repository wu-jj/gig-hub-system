package com.scxd.gig.organization.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 基础资料启用状态。
 * 停用后不再出现在派单候选与下拉选项中，但历史单据上的快照与引用保持不变。
 */
public enum AssetStatus {

    ENABLED,
    DISABLED;

    public static AssetStatus of(String value) {
        if (value == null || value.isBlank()) {
            return ENABLED;
        }
        String normalized = value.trim();
        for (AssetStatus status : values()) {
            if (status.name().equalsIgnoreCase(normalized)) {
                return status;
            }
        }
        throw new ServiceException(String.format("未知的状态【%s】，仅支持 ENABLED / DISABLED", value));
    }
}
