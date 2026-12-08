package com.scxd.gig.organization.dto;

import com.scxd.gig.organization.entity.Factory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 工厂资料。创建与修改共用，修改时 id 必填。
 */
@Schema(description = "工厂")
public record FactoryDTO(
        @Schema(description = "工厂标识，创建时为空，修改时必填")
        Long id,
        @Schema(description = "工厂编号")
        @NotBlank(message = "工厂编号不能为空")
        @Size(max = 32, message = "工厂编号长度不能超过32个字符")
        String code,
        @Schema(description = "工厂名称")
        @NotBlank(message = "工厂名称不能为空")
        @Size(max = 100, message = "工厂名称长度不能超过100个字符")
        String name,
        @Schema(description = "状态 ENABLED/DISABLED，缺省 ENABLED")
        String status
) {

    public static FactoryDTO of(Factory entity) {
        return new FactoryDTO(entity.getId(), entity.getCode(), entity.getName(),
                null == entity.getStatus() ? null : entity.getStatus().name());
    }
}
