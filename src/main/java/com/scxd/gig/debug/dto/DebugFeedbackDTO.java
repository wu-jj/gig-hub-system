package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugFeedback;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 现场准备不足反馈响应。反馈内容不可修改，处理结果只追加。
 */
@Schema(description = "现场准备不足反馈")
public record DebugFeedbackDTO(
        @Schema(description = "反馈编号 FB-NNNNNN")
        String feedbackNo,
        @Schema(description = "所属派发批次")
        Integer dispatchNo,
        @Schema(description = "所属调试轮次")
        Integer roundNo,
        @Schema(description = "条件不足项，多选逗号分隔")
        String items,
        @Schema(description = "现场具体说明")
        String description,
        @Schema(description = "反馈人标识")
        Long feedbackBy,
        @Schema(description = "反馈人身份快照")
        String feedbackSnapshot,
        @Schema(description = "反馈时间")
        LocalDateTime feedbackAt,
        @Schema(description = "是否已处理")
        Boolean handled,
        @Schema(description = "处理人标识")
        Long handledBy,
        @Schema(description = "处理时间")
        LocalDateTime handledAt,
        @Schema(description = "准备处理说明")
        String resolutionDescription,
        @Schema(description = "处理后重派的批次")
        Integer reissuedDispatchNo,
        @Schema(description = "操作流水")
        String operationNo
) {

    public static DebugFeedbackDTO of(DebugFeedback feedback) {
        return new DebugFeedbackDTO(
                feedback.getFeedbackNo(),
                feedback.getDispatchNo(),
                feedback.getRoundNo(),
                feedback.getItems(),
                feedback.getDescription(),
                feedback.getFeedbackBy(),
                feedback.getFeedbackSnapshot(),
                feedback.getFeedbackAt(),
                feedback.getHandled(),
                feedback.getHandledBy(),
                feedback.getHandledAt(),
                feedback.getResolutionDescription(),
                feedback.getReissuedDispatchNo(),
                feedback.getOperationNo()
        );
    }
}
