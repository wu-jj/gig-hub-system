package com.scxd.gig.purchase.dto;

import com.scxd.gig.purchase.entity.PurchaseItem;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 采购版本单响应。
 * 各履约环节的人员与时间分别返回，缺失环节保持为空，不用其他时间推断。
 *
 * @param purchaseNo           采购版本单号
 * @param groupNo              采购组号
 * @param version              申请版本
 * @param previousPurchaseNo   上一已驳回版本
 * @param repairNo             关联维修单号
 * @param factoryId            所属工厂
 * @param workshopId           所属车间
 * @param status               采购版本状态
 * @param currentReceiverId    当前领用责任人
 * @param requesterId          申请维修员
 * @param requesterSnapshot    申请时身份快照
 * @param submittedAt          申请提交时间
 * @param approvalResult       审批决定
 * @param approvalReason       审批原因
 * @param approvalBy           审批人
 * @param approvalSnapshot     审批时身份快照
 * @param approvalAt           审批时间
 * @param procuringBy          采购登记经办人
 * @param procuringSnapshot    采购登记时身份快照
 * @param procuringAt          采购登记时间
 * @param procuringDescription 采购说明
 * @param arrivedBy            到货登记人
 * @param arrivedSnapshot      到货登记时身份快照
 * @param arrivedAt            到货时间
 * @param receivedBy           领用人
 * @param receivedSnapshot     领用时身份快照
 * @param receivedAt           领用时间
 * @param businessVersion      业务版本
 * @param itemCount            物品行数
 * @param itemSummary          物品摘要
 * @param groupDate            分组日期
 * @param groupBy              分组口径
 */
@Schema(description = "采购版本单")
public record PurchaseOrderDTO(
        @Schema(description = "采购版本单号")
        String purchaseNo,

        @Schema(description = "采购组号")
        String groupNo,

        @Schema(description = "申请版本")
        Integer version,

        @Schema(description = "上一已驳回版本单号")
        String previousPurchaseNo,

        @Schema(description = "关联维修单号")
        String repairNo,

        @Schema(description = "所属工厂标识")
        Long factoryId,

        @Schema(description = "所属车间标识")
        Long workshopId,

        @Schema(description = "采购版本状态")
        String status,

        @Schema(description = "申请维修员标识")
        Long requesterId,

        @Schema(description = "当前领用责任人，待交接时为空")
        Long currentReceiverId,

        @Schema(description = "申请时身份快照")
        String requesterSnapshot,

        @Schema(description = "申请提交时间")
        LocalDateTime submittedAt,

        @Schema(description = "审批决定")
        String approvalResult,

        @Schema(description = "审批原因")
        String approvalReason,

        @Schema(description = "审批人标识")
        Long approvalBy,

        @Schema(description = "审批时身份快照")
        String approvalSnapshot,

        @Schema(description = "审批时间")
        LocalDateTime approvalAt,

        @Schema(description = "采购登记经办人标识")
        Long procuringBy,

        @Schema(description = "采购登记时身份快照")
        String procuringSnapshot,

        @Schema(description = "采购登记时间")
        LocalDateTime procuringAt,

        @Schema(description = "采购说明")
        String procuringDescription,

        @Schema(description = "到货登记人标识")
        Long arrivedBy,

        @Schema(description = "到货登记时身份快照")
        String arrivedSnapshot,

        @Schema(description = "到货时间")
        LocalDateTime arrivedAt,

        @Schema(description = "领用人标识")
        Long receivedBy,

        @Schema(description = "领用时身份快照")
        String receivedSnapshot,

        @Schema(description = "领用时间")
        LocalDateTime receivedAt,

        @Schema(description = "业务版本")
        Integer businessVersion,

        @Schema(description = "物品行数")
        Integer itemCount,

        @Schema(description = "物品摘要")
        String itemSummary,

        @Schema(description = "分组日期")
        LocalDate groupDate,

        @Schema(description = "分组口径，采购固定按申请提交日期")
        String groupBy
) {

    private static final int SUMMARY_MAX_ROWS = 3;

    private static final int SUMMARY_MAX_LENGTH = 500;

    public static PurchaseOrderDTO of(PurchaseOrder order, List<PurchaseItem> items) {
        return new PurchaseOrderDTO(
                order.getPurchaseNo(),
                order.getGroupNo(),
                order.getVersion(),
                order.getPreviousPurchaseNo(),
                order.getRepairNo(),
                order.getFactoryId(),
                order.getWorkshopId(),
                order.getStatus().name(),
                order.getRequesterId(),
                order.getCurrentReceiverId(),
                order.getRequesterSnapshot(),
                order.getSubmittedAt(),
                null == order.getApprovalResult() ? null : order.getApprovalResult().name(),
                order.getApprovalReason(),
                order.getApprovalBy(),
                order.getApprovalSnapshot(),
                order.getApprovalAt(),
                order.getProcuringBy(),
                order.getProcuringSnapshot(),
                order.getProcuringAt(),
                order.getProcuringDescription(),
                order.getArrivedBy(),
                order.getArrivedSnapshot(),
                order.getArrivedAt(),
                order.getReceivedBy(),
                order.getReceivedSnapshot(),
                order.getReceivedAt(),
                order.getBusinessVersion(),
                null == items ? 0 : items.size(),
                summarize(items),
                order.getSubmittedAt().toLocalDate(),
                "SUBMITTED"
        );
    }

    /**
     * 物品摘要只用于列表展示，不替代明细；超出行数或长度时截断并保留总行数。
     */
    private static String summarize(List<PurchaseItem> items) {
        if (null == items || items.isEmpty()) {
            return null;
        }
        StringBuilder summary = new StringBuilder();
        int rows = Math.min(items.size(), SUMMARY_MAX_ROWS);
        for (int index = 0; index < rows; index++) {
            PurchaseItem item = items.get(index);
            if (index > 0) {
                summary.append("；");
            }
            summary.append(item.getName())
                    .append(" ")
                    .append(item.getSpecification())
                    .append(" ×")
                    .append(item.getQuantity().stripTrailingZeros().toPlainString());
            if (null != item.getUnit() && !item.getUnit().isBlank()) {
                summary.append(" ").append(item.getUnit().trim());
            }
        }
        if (items.size() > SUMMARY_MAX_ROWS) {
            summary.append(" 等 ").append(items.size()).append(" 项");
        }
        String text = summary.toString();
        return text.length() > SUMMARY_MAX_LENGTH ? text.substring(0, SUMMARY_MAX_LENGTH) : text;
    }
}
