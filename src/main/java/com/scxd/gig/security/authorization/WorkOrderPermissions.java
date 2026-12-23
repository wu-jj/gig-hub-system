package com.scxd.gig.security.authorization;

import java.util.Set;

/** 工单组合操作沿用的既有权限，编号对应 RBAC 种子数据。 */
public final class WorkOrderPermissions {

    public static final Set<Long> WORKSHOP_WORKBENCH = Set.of(100111L, 100207L);

    public static final long CREATE_DEBUG = 100101L;

    public static final Set<Long> CREATE_AND_PUBLISH_DEBUG = Set.of(CREATE_DEBUG, 100102L);

    /** 采购管理动作对应的接口权限，登记到货和上传到货凭证分别校验。 */
    public static final long APPROVE_PURCHASE = 100302L;
    public static final long PROCURE = 100303L;
    public static final long ARRIVE_PURCHASE = 100304L;
    public static final long UPLOAD_ATTACHMENT = 100401L;

    private WorkOrderPermissions() {
    }
}
