package com.scxd.gig.repair.dto;

import com.scxd.gig.repair.entity.RepairWaitRecord;
import com.scxd.gig.repair.service.RepairTimes;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 待料区间响应。
 * 待料时长单独列示，不从维修工时中扣减；未结束区间只给出暂估时长。
 */
@Schema(description = "待料区间")
public record RepairWaitRecordDTO(
        @Schema(description = "所属维修轮次")
        Integer roundNo,
        @Schema(description = "关联采购版本单号")
        String purchaseNo,
        @Schema(description = "待料开始时间")
        LocalDateTime startedAt,
        @Schema(description = "待料结束时间，未结束为空")
        LocalDateTime endedAt,
        @Schema(description = "例外恢复原因")
        String resumeReason,
        @Schema(description = "开始人标识")
        Long startedBy,
        @Schema(description = "结束人标识")
        Long endedBy,
        @Schema(description = "产生本区间的操作流水")
        String operationNo,
        @Schema(description = "本段时长（分钟），未结束时为暂估")
        Long minutes,
        @Schema(description = "是否仍未结束")
        boolean open
) {

    /** 保留未关闭标记供核对，终态单不再给出持续增长的暂估值。 */
    public static RepairWaitRecordDTO of(RepairWaitRecord record, LocalDateTime estimateAt) {
        LocalDateTime end = record.isOpen() ? estimateAt : record.getEndedAt();
        return new RepairWaitRecordDTO(
                record.getRoundNo(),
                record.getPurchaseNo(),
                record.getStartedAt(),
                record.getEndedAt(),
                record.getResumeReason(),
                record.getStartedBy(),
                record.getEndedBy(),
                record.getOperationNo(),
                RepairTimes.duration(record.getStartedAt(), end),
                record.isOpen()
        );
    }
}
