package com.scxd.gig.catalog.dto;

import com.scxd.gig.catalog.entity.ProcessInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 工序资料。创建与修改共用，修改时 id 必填。
 */
@Schema(description = "工序")
public record ProcessDTO(
        @Schema(description = "工序标识，创建时为空，修改时必填")
        Long id,
        @Schema(description = "工序编号")
        @NotBlank(message = "工序编号不能为空")
        @Size(max = 32, message = "工序编号长度不能超过32个字符")
        String code,
        @Schema(description = "工序名称")
        @NotBlank(message = "工序名称不能为空")
        @Size(max = 100, message = "工序名称长度不能超过100个字符")
        String name,
        @Schema(description = "状态 ENABLED/DISABLED，缺省 ENABLED")
        String status
) {

    public static ProcessDTO of(ProcessInfo entity) {
        return new ProcessDTO(entity.getId(), entity.getCode(), entity.getName(),
                null == entity.getStatus() ? null : entity.getStatus().name());
    }
}
