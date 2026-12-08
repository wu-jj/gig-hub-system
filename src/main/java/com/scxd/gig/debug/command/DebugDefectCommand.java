package com.scxd.gig.debug.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 不合格尺寸明细行。
 * 每行三字段完整，可写单位或范围文本，不强制纯数字；行序按提交顺序保留。
 *
 * @param dimensionName 尺寸名称，例如孔径、孔距、长度
 * @param standard      标准要求，例如 10.00 ± 0.05 mm
 * @param measured      实测值，可带单位
 */
@Schema(description = "不合格尺寸明细行")
public record DebugDefectCommand(
        @Schema(description = "尺寸名称")
        @NotBlank(message = "尺寸名称不能为空")
        @Size(max = 100, message = "尺寸名称长度不能超过 100")
        String dimensionName,

        @Schema(description = "标准要求")
        @NotBlank(message = "标准要求不能为空")
        @Size(max = 200, message = "标准要求长度不能超过 200")
        String standard,

        @Schema(description = "实测值")
        @NotBlank(message = "实测值不能为空")
        @Size(max = 200, message = "实测值长度不能超过 200")
        String measured
) {
}
