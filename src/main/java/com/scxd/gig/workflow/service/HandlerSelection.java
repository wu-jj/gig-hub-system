package com.scxd.gig.workflow.service;

import com.scxd.gig.security.authentication.user.domain.UserInfo;
import lombok.RequiredArgsConstructor;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 一次经办人查找的限制与跳过原因。仅在本次查找中使用，不跨请求缓存权限。
 * 同一候选人可能同时出现在代理、直属及兜底名单中，审计原因按首次遇到的顺序去重。
 */
@RequiredArgsConstructor
final class HandlerSelection {

    static final long COORDINATE = 100211L;
    static final long CONFIRM = 100204L;
    static final long APPROVE = 100212L;

    private final long permission;
    private final Long applicant;
    private final Set<String> skipped = new LinkedHashSet<>();

    /** 借人申请不能由申请人自己批准。验收、审批分别检查实际办理权限。 */
    boolean permits(Long id, UserInfo person) {
        if (id.equals(applicant)) {
            skipped.add("跳过申请人，禁止自批");
            return false;
        }
        if (!person.getAuthorityCodes(person.getRoles()).contains(permission)) {
            String name = permission == CONFIRM ? "验收" : permission == APPROVE ? "增援审批" : "协调";
            skipped.add("跳过缺少" + name + "权限的经办人");
            return false;
        }
        return true;
    }

    /** 流水会展示给工单参与者，只保留原因类别，不披露其他人的账号和权限清单。 */
    String auditReason() {
        return skipped.isEmpty() ? null : String.join("，", skipped);
    }
}
