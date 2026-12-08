package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugDefect;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 不合格尺寸明细响应。行序由 seq 保留，每行三字段完整。
 */
@Schema(description = "不合格尺寸明细")
public record DebugDefectDTO(
        @Schema(description = "行序")
        Integer seq,
        @Schema(description = "尺寸名称")
        String dimensionName,
        @Schema(description = "标准要求")
        String standard,
        @Schema(description = "实测值")
        String measured
) {

    public static DebugDefectDTO of(DebugDefect defect) {
        return new DebugDefectDTO(
                defect.getSeq(),
                defect.getDimensionName(),
                defect.getStandard(),
                defect.getMeasured()
        );
    }
}
