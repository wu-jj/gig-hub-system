package com.scxd.gig.attachment.dto;

import com.scxd.gig.attachment.entity.Attachment;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 附件响应。
 * 原图与水印图分别给出对象键；水印未生成时 watermarkedKey 为空，前端按原图展示。
 */
@Schema(description = "照片与附件")
public record AttachmentDTO(
        @Schema(description = "附件编号 AT-NNNNNN")
        String attachmentNo,
        @Schema(description = "业务类型 DEBUG/REPAIR/PURCHASE/FEEDBACK")
        String bizType,
        @Schema(description = "业务单号")
        String bizNo,
        @Schema(description = "所属轮次")
        Integer roundNo,
        @Schema(description = "所属派发批次")
        Integer dispatchNo,
        @Schema(description = "采购版本")
        Integer purchaseVersion,
        @Schema(description = "照片阶段")
        String stage,
        @Schema(description = "机台水印内容")
        String machineCode,
        @Schema(description = "原图对象键")
        String objectKey,
        @Schema(description = "水印图对象键，暂未生成时为空")
        String watermarkedKey,
        @Schema(description = "内容类型")
        String contentType,
        @Schema(description = "文件大小（字节）")
        Long fileSize,
        @Schema(description = "拍摄时间（设备时间）")
        LocalDateTime shotAt,
        @Schema(description = "服务器确认时间")
        LocalDateTime uploadedAt,
        @Schema(description = "上传人账号标识")
        Long uploaderId,
        @Schema(description = "上传时身份快照")
        String uploaderSnapshot,
        @Schema(description = "补拍关联原照编号")
        String relatedOriginalNo,
        @Schema(description = "补拍原因")
        String supplementReason,
        @Schema(description = "弱网本地记录号")
        String clientRecordId,
        @Schema(description = "同步状态，已确认固定 CONFIRMED")
        String syncStatus,
        @Schema(description = "操作流水 OP-NNNNNN")
        String operationNo
) {

    public static AttachmentDTO of(Attachment attachment) {
        return new AttachmentDTO(
                attachment.getAttachmentNo(),
                attachment.getBizType() == null ? null : attachment.getBizType().name(),
                attachment.getBizNo(),
                attachment.getRoundNo(),
                attachment.getDispatchNo(),
                attachment.getPurchaseVersion(),
                attachment.getStage() == null ? null : attachment.getStage().name(),
                attachment.getMachineCode(),
                attachment.getObjectKey(),
                attachment.getWatermarkedKey(),
                attachment.getContentType(),
                attachment.getFileSize(),
                attachment.getShotAt(),
                attachment.getUploadedAt(),
                attachment.getUploaderId(),
                attachment.getUploaderSnapshot(),
                attachment.getRelatedOriginalNo(),
                attachment.getSupplementReason(),
                attachment.getClientRecordId(),
                attachment.getSyncStatus() == null ? null : attachment.getSyncStatus().name(),
                attachment.getOperationNo()
        );
    }
}
