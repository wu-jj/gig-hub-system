package com.scxd.gig.attachment.command;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 附件上传命令。
 * 由 multipart 表单字段组装，字段解析与业务校验在服务层完成，非法输入不形成有效凭证。
 *
 * @param bizType           业务类型 DEBUG/REPAIR/PURCHASE/FEEDBACK
 * @param bizNo             业务单号
 * @param stage             照片阶段
 * @param roundNo           所属轮次
 * @param dispatchNo        所属派发批次
 * @param purchaseVersion   采购版本
 * @param machineCode       机台水印内容，工位照与到岗照必填
 * @param shotAt            拍摄时间（设备时间），ISO-8601
 * @param relatedOriginalNo 补拍关联原照编号，补拍必填
 * @param supplementReason  补拍原因，补拍必填
 * @param clientRecordId    弱网本地记录号，重传保持一致
 */
@Schema(description = "附件上传")
public record AttachmentUploadCommand(
        @Schema(description = "业务类型 DEBUG/REPAIR/PURCHASE/FEEDBACK")
        String bizType,
        @Schema(description = "业务单号")
        String bizNo,
        @Schema(description = "照片阶段")
        String stage,
        @Schema(description = "所属轮次")
        Integer roundNo,
        @Schema(description = "所属派发批次")
        Integer dispatchNo,
        @Schema(description = "采购版本")
        Integer purchaseVersion,
        @Schema(description = "机台水印内容，工位照与到岗照必填")
        String machineCode,
        @Schema(description = "拍摄时间（设备时间），ISO-8601")
        String shotAt,
        @Schema(description = "补拍关联原照编号，补拍必填")
        String relatedOriginalNo,
        @Schema(description = "补拍原因，补拍必填")
        String supplementReason,
        @Schema(description = "弱网本地记录号，重传保持一致")
        String clientRecordId
) {
}
