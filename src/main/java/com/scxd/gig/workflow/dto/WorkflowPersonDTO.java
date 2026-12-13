package com.scxd.gig.workflow.dto;

import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.domain.UserInfo;

import java.util.List;

/** 排班与汇报关系候选。仅返回岗位识别所需字段。 */
public record WorkflowPersonDTO(Long id, String displayName, String employeeNo, Long workshopId, List<String> roles) {
    public static WorkflowPersonDTO of(UserInfo user) {
        return new WorkflowPersonDTO(user.getId(), user.displayLabel(), user.getEmployeeNo(), user.getWorkshopId(),
                user.getRoles().stream().map(RoleInfo::getRoleName).sorted().toList());
    }
}
