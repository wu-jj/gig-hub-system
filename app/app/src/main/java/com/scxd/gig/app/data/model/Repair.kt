package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 维修单列表与主单。 */
@Serializable
data class RepairOrderDto(
    val repairNo: String? = null,
    val status: String? = null,
    val objectType: String? = null,
    val factoryId: Long? = null,
    val workshopId: Long? = null,
    val machineId: Long? = null,
    val machineCode: String? = null,
    val machineName: String? = null,
    val fixtureAssetId: Long? = null,
    val objectName: String? = null,
    val objectCode: String? = null,
    val station: String? = null,
    val faultDescription: String? = null,
    val faultType: String? = null,
    val urgency: String? = null,
    val expectedAt: String? = null,
    val remark: String? = null,
    val assignType: String? = null,
    val assigneeId: Long? = null,
    val assigneeSnapshot: String? = null,
    val currentHandlerId: Long? = null,
    val currentAssignmentId: Long? = null,
    val statusChangedAt: String? = null,
    val escalationLevel: Int? = null,
    val relatedRepairNo: String? = null,
    val dispatchedAt: String? = null,
    val dispatchedBy: Long? = null,
    val dispatchedSnapshot: String? = null,
    val currentRoundNo: Int? = null,
    val reworkCount: Int? = null,
    val correctionCount: Int? = null,
    val acceptedAt: String? = null,
    val doneAt: String? = null,
    val downtimeStart: String? = null,
    val downtimeEnd: String? = null,
    val voidReason: String? = null,
    val voidAt: String? = null,
    val businessVersion: Int? = null,
    val groupDate: String? = null,
    val groupBy: String? = null,
    val createdTime: String? = null
)

/** 维修单详情。 */
@Serializable
data class RepairOrderDetailDto(
    val order: RepairOrderDto? = null,
    val rounds: List<RepairRoundDto> = emptyList(),
    val waitRecords: List<RepairWaitRecordDto> = emptyList(),
    val attachments: List<AttachmentDto> = emptyList(),
    val events: List<AuditDto> = emptyList(),
    val timing: RepairTimingDto? = null,
    val purchaseGroups: List<RepairPurchaseGroupDto> = emptyList(),
    val assignments: List<RepairAssignmentDto> = emptyList(),
    val exceptions: List<RepairExceptionDto> = emptyList(),
    val availableActions: List<String> = emptyList(),
    val currentHandlerName: String? = null,
    /** 仅对有作废权限但仍有未处置采购的经办人提示原因。 */
    val voidBlockedByPurchase: Boolean = false
)

@Serializable
data class RepairPurchaseGroupDto(
    val groupNo: String,
    val purchaseNo: String,
    val version: Int,
    val status: String
)

/** 维修轮次与主任结论。 */
@Serializable
data class RepairRoundDto(
    val roundNo: Int? = null,
    val reasonType: String? = null,
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val confirmRequestedAt: String? = null,
    val confirmResult: String? = null,
    val confirmReason: String? = null,
    val confirmBy: Long? = null,
    val confirmAt: String? = null,
    val correctionReason: String? = null,
    val relatedRoundNo: Int? = null,
    val operationNo: String? = null,
    val repairMinutes: Long? = null,
    val elapsedMinutes: Long? = null,
    val inProgress: Boolean = false
)

/** 待料区间。 */
@Serializable
data class RepairWaitRecordDto(
    val roundNo: Int? = null,
    val purchaseNo: String? = null,
    val startedAt: String? = null,
    val endedAt: String? = null,
    val resumeReason: String? = null,
    val startedBy: Long? = null,
    val endedBy: Long? = null,
    val operationNo: String? = null,
    val minutes: Long? = null,
    val open: Boolean = false
)

/** 维修单计时。 */
@Serializable
data class RepairTimingDto(
    val responseMinutes: Long? = null,
    val repairMinutes: Long? = null,
    val currentRoundElapsedMinutes: Long? = null,
    val waitMinutes: Long? = null,
    val openWaitMinutes: Long? = null,
    val hasOpenWait: Boolean = false,
    val cycleMinutes: Long? = null,
    val downtimeMinutes: Long? = null,
    /** 旧版接口无异常字段，仍可用轮次和独立起止时间识别倒置。 */
    val abnormal: Boolean = false,
    val anomalies: List<String> = emptyList()
)

/** 维修线写动作结果。 */
@Serializable
data class RepairActionResult(
    val repairNo: String? = null,
    val status: String? = null,
    val currentRoundNo: Int? = null,
    val reworkCount: Int? = null,
    val correctionCount: Int? = null,
    val assigneeId: Long? = null,
    val businessVersion: Int? = null,
    val operationNo: String? = null,
    val occurredAt: String? = null
)
