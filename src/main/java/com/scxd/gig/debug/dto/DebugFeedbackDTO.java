package com.scxd.gig.debug.dto;

import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.debug.entity.DebugFeedback;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
        String operationNo,
        @Schema(description = "本次反馈的现场照及其补拍编号")
        List<String> attachmentNos
) {

    public static DebugFeedbackDTO of(DebugFeedback feedback, List<AttachmentDTO> attachments) {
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
                feedback.getOperationNo(),
                photoNumbers(feedback, attachments)
        );
    }

    /** 反馈提交即结束本次派发。同一轮重派后仍只关联原批次、原反馈人拍摄的反馈照。 */
    private static List<String> photoNumbers(DebugFeedback feedback, List<AttachmentDTO> attachments) {
        Set<String> numbers = new LinkedHashSet<>();
        for (AttachmentDTO photo : attachments) {
            boolean sameTask = "DEBUG".equals(photo.bizType()) && feedback.getOrderNo().equals(photo.bizNo())
                    && feedback.getDispatchNo().equals(photo.dispatchNo()) && feedback.getRoundNo().equals(photo.roundNo());
            boolean byFeedbackNo = "FEEDBACK".equals(photo.bizType()) && feedback.getFeedbackNo().equals(photo.bizNo());
            if ((sameTask || byFeedbackNo) && feedback.getFeedbackBy().equals(photo.uploaderId())
                    && "FEEDBACK".equals(photo.stage()) && "CONFIRMED".equals(photo.syncStatus())) {
                numbers.add(photo.attachmentNo());
            }
        }
        List<String> originals = List.copyOf(numbers);
        for (AttachmentDTO photo : attachments) {
            if ("SUPPLEMENT".equals(photo.stage()) && "CONFIRMED".equals(photo.syncStatus())
                    && feedback.getFeedbackBy().equals(photo.uploaderId()) && photo.relatedOriginalNo() != null
                    && originals.contains(photo.relatedOriginalNo())) {
                numbers.add(photo.attachmentNo());
            }
        }
        return List.copyOf(numbers);
    }
}
