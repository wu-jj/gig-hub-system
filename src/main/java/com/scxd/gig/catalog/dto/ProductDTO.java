package com.scxd.gig.catalog.dto;

import com.scxd.gig.catalog.entity.Product;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 调试产品资料。创建与修改共用，修改时 id 必填。
 */
@Schema(description = "调试产品")
public record ProductDTO(
        @Schema(description = "产品标识，创建时为空，修改时必填")
        Long id,
        @Schema(description = "产品编号")
        @NotBlank(message = "产品编号不能为空")
        @Size(max = 32, message = "产品编号长度不能超过32个字符")
        String code,
        @Schema(description = "产品型号")
        @NotBlank(message = "产品型号不能为空")
        @Size(max = 100, message = "产品型号长度不能超过100个字符")
        String model,
        @Schema(description = "状态 ENABLED/DISABLED，缺省 ENABLED")
        String status,
        @Schema(description = "可用工序标识；修改时传 null 表示保持原关联，传空集合表示清空")
        List<Long> processIds
) {

    public static ProductDTO of(Product entity, List<Long> processIds) {
        return new ProductDTO(entity.getId(), entity.getCode(), entity.getModel(),
                null == entity.getStatus() ? null : entity.getStatus().name(), processIds);
    }
}
