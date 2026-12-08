package com.scxd.gig.organization.dto;

import com.scxd.gig.organization.entity.Machine;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 机台资料。创建与修改共用，修改时 id 必填。
 */
@Schema(description = "机台")
public record MachineDTO(
        @Schema(description = "机台标识，创建时为空，修改时必填")
        Long id,
        @Schema(description = "所属工厂")
        @NotNull(message = "所属工厂不能为空")
        Long factoryId,
        @Schema(description = "所属车间")
        @NotNull(message = "所属车间不能为空")
        Long workshopId,
        @Schema(description = "所属产线，可空；非空时必须与机台同车间")
        Long lineId,
        @Schema(description = "机台号，照片水印使用")
        @NotBlank(message = "机台号不能为空")
        @Size(max = 32, message = "机台号长度不能超过32个字符")
        String code,
        @Schema(description = "机台名称")
        @Size(max = 100, message = "机台名称长度不能超过100个字符")
        String name,
        @Schema(description = "状态 ENABLED/DISABLED，缺省 ENABLED")
        String status
) {

    public static MachineDTO of(Machine entity) {
        return new MachineDTO(entity.getId(), entity.getFactoryId(), entity.getWorkshopId(), entity.getLineId(),
                entity.getCode(), entity.getName(), null == entity.getStatus() ? null : entity.getStatus().name());
    }
}
