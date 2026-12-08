package com.scxd.gig.organization.dto;

import com.scxd.gig.organization.entity.ProductionLine;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 产线资料。创建与修改共用，修改时 id 必填。
 */
@Schema(description = "产线")
public record ProductionLineDTO(
        @Schema(description = "产线标识，创建时为空，修改时必填")
        Long id,
        @Schema(description = "所属工厂")
        @NotNull(message = "所属工厂不能为空")
        Long factoryId,
        @Schema(description = "所属车间")
        @NotNull(message = "所属车间不能为空")
        Long workshopId,
        @Schema(description = "产线编号")
        @NotBlank(message = "产线编号不能为空")
        @Size(max = 32, message = "产线编号长度不能超过32个字符")
        String code,
        @Schema(description = "产线名称")
        @NotBlank(message = "产线名称不能为空")
        @Size(max = 100, message = "产线名称长度不能超过100个字符")
        String name,
        @Schema(description = "状态 ENABLED/DISABLED，缺省 ENABLED")
        String status
) {

    public static ProductionLineDTO of(ProductionLine entity) {
        return new ProductionLineDTO(entity.getId(), entity.getFactoryId(), entity.getWorkshopId(), entity.getCode(),
                entity.getName(), null == entity.getStatus() ? null : entity.getStatus().name());
    }
}
