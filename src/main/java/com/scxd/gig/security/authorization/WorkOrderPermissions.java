package com.scxd.gig.security.authorization;

import java.util.Set;

/** 工单组合操作沿用的既有权限，编号对应 RBAC 种子数据。 */
public final class WorkOrderPermissions {

    public static final Set<Long> WORKSHOP_WORKBENCH = Set.of(100111L, 100207L);

    public static final Set<Long> CREATE_AND_PUBLISH_DEBUG = Set.of(100101L, 100102L);

    private WorkOrderPermissions() {
    }
}
