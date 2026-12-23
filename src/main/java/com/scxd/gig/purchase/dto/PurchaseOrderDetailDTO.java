package com.scxd.gig.purchase.dto;

import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.audit.dto.AuditDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 采购版本单详情响应。
 * 汇总本版本主单、物品明细、同采购组全部版本历史、已确认附件与完整事件时间线；
 * 旧版本明细、审批决定与驳回原因全部保留，不做覆盖。
 */
@Schema(description = "采购版本单详情")
public record PurchaseOrderDetailDTO(
        @Schema(description = "采购版本单主单")
        PurchaseOrderDTO order,

        @Schema(description = "本版本物品明细，按行序升序")
        List<PurchaseItemDTO> items,

        @Schema(description = "同采购组全部版本，按版本号升序，含已驳回旧版本")
        List<PurchaseOrderDTO> versions,

        @Schema(description = "本版本已确认附件，按上传时间升序")
        List<AttachmentDTO> attachments,

        @Schema(description = "完整事件时间线，按业务生效时间升序")
        List<AuditDTO> events,

        @Schema(description = "本版本可执行的管理操作：APPROVE、PROCURE、UPLOAD_ARRIVED、ARRIVE")
        List<String> managementActions
) {
}
