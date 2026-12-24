package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 调试单列表与主单。 */
@Serializable
data class DebugOrderDto(
    val orderNo: String? = null,
    val status: String? = null,
    val preparationStatus: String? = null,
    val factoryId: Long? = null,
    val workshopId: Long? = null,
    val lineId: Long? = null,
    val machineId: Long? = null,
    val machineCode: String? = null,
    val machineName: String? = null,
    val productId: Long? = null,
    val productModel: String? = null,
    val processId: Long? = null,
    val processName: String? = null,
    val programDescription: String? = null,
    val currentAssigneeId: Long? = null,
    val assigneeSnapshot: String? = null,
    val currentDispatchNo: Int? = null,
    val currentRoundNo: Int? = null,
    val reworkCount: Int? = null,
    val correctionCount: Int? = null,
    val firstDispatchedAt: String? = null,
    val latestDispatchedAt: String? = null,
    val expectedAt: String? = null,
    val remark: String? = null,
    val completedAt: String? = null,
    val voidReason: String? = null,
    val voidAt: String? = null,
    val businessVersion: Int? = null,
    val groupDate: String? = null,
    val groupBy: String? = null,
    val createdTime: String? = null
)

/** 调试单详情。 */
@Serializable
data class DebugOrderDetailDto(
    val order: DebugOrderDto? = null,
    val prepRecords: List<DebugPrepRecordDto> = emptyList(),
    val dispatches: List<DebugDispatchDto> = emptyList(),
    val feedbacks: List<DebugFeedbackDto> = emptyList(),
    val rounds: List<DebugRoundDto> = emptyList(),
    val attachments: List<AttachmentDto> = emptyList(),
    val events: List<AuditDto> = emptyList()
)

/** 准备确认记录。 */
@Serializable
data class DebugPrepRecordDto(
    val result: String? = null,
    val items: String? = null,
    val description: String? = null,
    /** 新版建单返回明确勾选的项目，旧记录空值不能按已准备解释。 */
    val preparedItems: List<String>? = null,
    val relatedFeedbackNo: String? = null,
    val confirmedBy: Long? = null,
    val confirmedSnapshot: String? = null,
    val confirmedAt: String? = null,
    val operationNo: String? = null
)

/** 派发批次。 */
@Serializable
data class DebugDispatchDto(
    val dispatchNo: Int? = null,
    val assignType: String? = null,
    val assigneeId: Long? = null,
    val assigneeSnapshot: String? = null,
    val candidateSnapshot: String? = null,
    val dispatchedBy: Long? = null,
    val dispatchedSnapshot: String? = null,
    val dispatchedAt: String? = null,
    val acceptedBy: Long? = null,
    val acceptedAt: String? = null,
    val operationNo: String? = null
)

/** 现场准备不足反馈。 */
@Serializable
data class DebugFeedbackDto(
    val feedbackNo: String? = null,
    val dispatchNo: Int? = null,
    val roundNo: Int? = null,
    val items: String? = null,
    val description: String? = null,
    val feedbackBy: Long? = null,
    val feedbackSnapshot: String? = null,
    val feedbackAt: String? = null,
    val handled: Boolean? = null,
    val handledBy: Long? = null,
    val handledAt: String? = null,
    val resolutionDescription: String? = null,
    val reissuedDispatchNo: Int? = null,
    val operationNo: String? = null,
    /** 本次反馈已确认的现场照及补拍编号，旧服务不返回时不推测归属。 */
    val attachmentNos: List<String> = emptyList()
)

/** 调试轮次与检验结论。 */
@Serializable
data class DebugRoundDto(
    val roundNo: Int? = null,
    val dispatchNo: Int? = null,
    val reasonType: String? = null,
    val description: String? = null,
    val submittedBy: Long? = null,
    val submittedSnapshot: String? = null,
    val submittedAt: String? = null,
    val claimedBy: Long? = null,
    val claimedSnapshot: String? = null,
    val claimedAt: String? = null,
    val inspectionResult: String? = null,
    val inspectedBy: Long? = null,
    val inspectedSnapshot: String? = null,
    val inspectedAt: String? = null,
    val inspectionRemark: String? = null,
    val correctionReason: String? = null,
    val relatedRoundNo: Int? = null,
    val operationNo: String? = null,
    val defects: List<DebugDefectDto> = emptyList()
)

/** 不合格尺寸明细。 */
@Serializable
data class DebugDefectDto(
    val seq: Int? = null,
    val dimensionName: String? = null,
    val standard: String? = null,
    val measured: String? = null
)

/** 本车间待检池条目。 */
@Serializable
data class InspectionPoolDto(
    val dispatchDate: String? = null,
    val orderNo: String? = null,
    val roundNo: Int? = null,
    val dispatchNo: Int? = null,
    val productModel: String? = null,
    val processName: String? = null,
    val machineCode: String? = null,
    val machineName: String? = null,
    val assigneeSnapshot: String? = null,
    val orderStatus: String? = null,
    val submittedAt: String? = null,
    val claimedBy: Long? = null,
    val claimedSnapshot: String? = null,
    val claimedAt: String? = null,
    val claimState: String? = null
)

/** 调试线写动作结果。 */
@Serializable
data class DebugActionResult(
    val orderNo: String? = null,
    val status: String? = null,
    val preparationStatus: String? = null,
    val currentDispatchNo: Int? = null,
    val currentRoundNo: Int? = null,
    val currentAssigneeId: Long? = null,
    val reworkCount: Int? = null,
    val correctionCount: Int? = null,
    val businessVersion: Int? = null,
    val feedbackNo: String? = null,
    val operationNo: String? = null,
    val occurredAt: String? = null
)
