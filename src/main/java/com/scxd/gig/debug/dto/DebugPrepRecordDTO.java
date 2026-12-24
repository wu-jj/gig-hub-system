package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugPrepRecord;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 准备确认记录响应。历史确认全部保留，不被后续确认覆盖。
 */
@Schema(description = "准备确认记录")
public record DebugPrepRecordDTO(
        @Schema(description = "准备结果：UNFINISHED/COMPLETED")
        String result,
        @Schema(description = "兼容旧端，未确认时为准备缺项，已确认时为确认项目")
        String items,
        @Schema(description = "本次保存的已准备项目，历史缺项记录不反推")
        List<String> preparedItems,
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

    public static DebugPrepRecordDTO of(DebugPrepRecord record, String items, List<String> preparedItems) {
        return new DebugPrepRecordDTO(
                record.getResult().name(),
                items,
                preparedItems,
                record.getDescription(),
                record.getRelatedFeedbackNo(),
                record.getConfirmedBy(),
                record.getConfirmedSnapshot(),
                record.getConfirmedAt(),
                record.getOperationNo()
        );
    }
}
