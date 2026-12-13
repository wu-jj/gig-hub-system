package com.scxd.gig.workflow.dto;

import com.scxd.gig.organization.entity.Workshop;

/** 排班页面可选车间，只返回选择与工厂校验所需字段。 */
public record WorkflowWorkshopDTO(Long id, String name, Long factoryId) {
    public static WorkflowWorkshopDTO of(Workshop shop) {
        return new WorkflowWorkshopDTO(shop.getId(), shop.getName(), shop.getFactoryId());
    }
}
