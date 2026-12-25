package com.scxd.gig.repair.dto;

import com.scxd.gig.repair.entity.RepairOrder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 维修单列表与主单响应。
 * 日期分组口径：维修单统一按报修派工日期分组，统计归属时间同样取报修派工时间。
 */
@Schema(description = "维修单")
public record RepairOrderDTO(
        @Schema(description = "维修单号 WO-yyyyMMdd-NNN")
        String repairNo,
        @Schema(description = "维修状态")
        String status,
        @Schema(description = "维修对象类型：EQUIPMENT/FIXTURE")
        String objectType,
        @Schema(description = "工厂标识")
        Long factoryId,
        @Schema(description = "车间标识")
        Long workshopId,
        @Schema(description = "机台标识")
        Long machineId,
        @Schema(description = "机台号或工位快照，照片水印内容")
        String machineCode,
        @Schema(description = "机台名称快照")
        String machineName,
        @Schema(description = "检具标识")
        Long fixtureAssetId,
        @Schema(description = "维修对象名称")
        String objectName,
        @Schema(description = "维修对象编号")
        String objectCode,
        @Schema(description = "检具所在工位")
        String station,
        @Schema(description = "故障说明")
        String faultDescription,
        @Schema(description = "故障分类编码")
        String faultType,
        @Schema(description = "紧急程度：NORMAL/URGENT")
        String urgency,
        @Schema(description = "期望修复时间")
        LocalDateTime expectedAt,
        @Schema(description = "备注")
        String remark,
        @Schema(description = "派工方式：DESIGNATED/RANDOM")
        String assignType,
        @Schema(description = "被派维修员标识")
        Long assigneeId,
        @Schema(description = "被派维修员身份快照")
        String assigneeSnapshot,
        @Schema(description = "报修派工时间，统计归属时间")
        LocalDateTime dispatchedAt,
        @Schema(description = "报修派工人标识")
        Long dispatchedBy,
        @Schema(description = "报修派工人身份快照")
        String dispatchedSnapshot,
        @Schema(description = "当前维修轮次")
        Integer currentRoundNo,
        @Schema(description = "主任退回返工次数")
        Integer reworkCount,
        @Schema(description = "误确认纠错次数")
        Integer correctionCount,
        @Schema(description = "首轮接单时间，响应时长起点")
        LocalDateTime acceptedAt,
        @Schema(description = "结单时间，主任验收通过时记录，区别于各轮维修完工时间")
        LocalDateTime doneAt,
        @Schema(description = "独立停机开始时间，缺值表示未采集")
        LocalDateTime downtimeStart,
        @Schema(description = "独立停机结束时间，缺值表示未采集")
        LocalDateTime downtimeEnd,
        @Schema(description = "作废原因")
        String voidReason,
        @Schema(description = "作废时间")
        LocalDateTime voidAt,
        @Schema(description = "当前业务版本")
        Integer businessVersion,
        @Schema(description = "分组日期")
        LocalDate groupDate,
        @Schema(description = "分组口径：DISPATCHED 报修派工日期")
        String groupBy,
        @Schema(description = "创建时间")
        LocalDateTime createdTime,
        @Schema(description = "主修派工批次标识")
        Long currentAssignmentId,
        @Schema(description = "当前经办领导")
        Long currentHandlerId,
        @Schema(description = "状态变化时间")
        LocalDateTime statusChangedAt,
        @Schema(description = "本阶段升级层级")
        Integer escalationLevel,
        @Schema(description = "关联的原单号")
        String relatedRepairNo
) {

    public static RepairOrderDTO of(RepairOrder order) {
        return new RepairOrderDTO(
                order.getRepairNo(),
                order.getStatus().name(),
                order.getObjectType().name(),
                order.getFactoryId(),
                order.getWorkshopId(),
                order.getMachineId(),
                order.getMachineCode(),
                order.getMachineName(),
                order.getFixtureAssetId(),
                order.getObjectName(),
                order.getObjectCode(),
                order.getStation(),
                order.getFaultDescription(),
                order.getFaultType(),
                order.getUrgency().name(),
                order.getExpectedAt(),
                order.getRemark(),
                order.getAssignType().name(),
                order.getAssigneeId(),
                order.getAssigneeSnapshot(),
                order.getDispatchedAt(),
                order.getDispatchedBy(),
                order.getDispatchedSnapshot(),
                order.getCurrentRoundNo(),
                order.getReworkCount(),
                order.getCorrectionCount(),
                order.getAcceptedAt(),
                order.getDoneAt(),
                order.getDowntimeStart(),
                order.getDowntimeEnd(),
                order.getVoidReason(),
                order.getVoidAt(),
                order.getBusinessVersion(),
                order.getDispatchedAt().toLocalDate(),
                "DISPATCHED",
                order.getCreatedTime(),
                order.getCurrentAssignmentId(),
                order.getCurrentHandlerId(),
                order.getStatusChangedAt(),
                order.getEscalationLevel(),
                order.getRelatedRepairNo()
        );
    }
}
