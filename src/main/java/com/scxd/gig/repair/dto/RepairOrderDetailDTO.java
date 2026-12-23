package com.scxd.gig.repair.dto;

import com.scxd.gig.attachment.dto.AttachmentDTO;
import com.scxd.gig.audit.dto.AuditDTO;
import com.scxd.gig.purchase.enums.PurchaseOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 维修单详情响应。
 * 汇总主单、历轮到岗完工与主任结论、待料区间、已确认附件、完整事件时间线与单据计时；
 * 历史记录全部保留，不做覆盖。
 */
@Schema(description = "维修单详情")
public record RepairOrderDetailDTO(
        @Schema(description = "维修单主单")
        RepairOrderDTO order,
        @Schema(description = "维修轮次与主任结论，按轮次升序")
        List<RepairRoundDTO> rounds,
        @Schema(description = "待料区间，按开始时间升序")
        List<RepairWaitRecordDTO> waitRecords,
        @Schema(description = "本单已确认附件，按上传时间升序")
        List<AttachmentDTO> attachments,
        @Schema(description = "完整事件时间线，按业务生效时间升序")
        List<AuditDTO> events,
        @Schema(description = "单据计时：响应、工时、待料、周期与独立停机")
        RepairTimingDTO timing,
        @Schema(description = "可读采购组的最新版本")
        List<PurchaseGroup> purchaseGroups,
        @Schema(description = "历次主修和协作派工")
        List<RepairAssignmentDTO> assignments,
        @Schema(description = "异常、核实记录及跨车间协作审批")
        List<RepairExceptionDTO> exceptions,
        @Schema(description = "当前人按实时权限及单据状态可办理的动作")
        List<String> availableActions,
        @Schema(description = "当前经办领导称呼")
        String currentHandlerName,
        @Schema(description = "当前经办人原可作废，但仍有未处置采购")
        Boolean voidBlockedByPurchase
) {
    public record PurchaseGroup(String groupNo, String purchaseNo, Integer version, PurchaseOrderStatus status) {
    }
}
