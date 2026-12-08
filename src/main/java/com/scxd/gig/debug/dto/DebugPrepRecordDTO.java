package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugPrepRecord;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 准备确认记录响应。历史确认全部保留，不被后续确认覆盖。
 */
@Schema(description = "准备确认记录")
public record DebugPrepRecordDTO(
        @Schema(description = "准备结果：UNFINISHED/COMPLETED")
        String result,
        @Schema(description = "准备项目，多选逗号分隔")
        String items,
        @Schema(description = "准备说明")
        String description,
        @Schema(description = "关联的现场反馈编号")
        String relatedFeedbackNo,
        @Schema(description = "确认人标识")
        Long confirmedBy,
        @Schema(description = "确认人身份快照")
        String confirmedSnapshot,
        @Schema(description = "确认时间")
        LocalDateTime confirmedAt,
        @Schema(description = "操作流水")
        String operationNo
) {

    public static DebugPrepRecordDTO of(DebugPrepRecord record) {
        return new DebugPrepRecordDTO(
                record.getResult().name(),
                record.getItems(),
                record.getDescription(),
                record.getRelatedFeedbackNo(),
                record.getConfirmedBy(),
                record.getConfirmedSnapshot(),
                record.getConfirmedAt(),
                record.getOperationNo()
        );
    }
}
