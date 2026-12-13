package com.scxd.gig.report.dto;

import com.scxd.gig.organization.entity.Workshop;
import io.swagger.v3.oas.annotations.media.Schema;

/** 统计页面使用的车间选项，避免为了看报表额外授予排班、组织维护权限。 */
@Schema(description = "报表可选车间")
public record ReportWorkshopDTO(
        @Schema(description = "车间标识") Long id,
        @Schema(description = "车间名称") String name,
        @Schema(description = "所属工厂标识") Long factoryId
) {
    public static ReportWorkshopDTO of(Workshop shop) {
        return new ReportWorkshopDTO(shop.getId(), shop.getName(), shop.getFactoryId());
    }
}
