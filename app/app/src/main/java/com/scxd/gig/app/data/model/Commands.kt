package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------
// 认证
// ---------------------------------------------------------------------------

/** 登录请求体；端类型走请求头 X-Client-Type。 */
@Serializable
data class LoginRequest(
    val username: String,
    val password: String
)

// ---------------------------------------------------------------------------
// 调试线动作
// ---------------------------------------------------------------------------

/** 保存待准备。准备未完成时至少记录一项缺项。 */
@Serializable
data class DebugCreateRequest(
    val requestId: String,
    val machineId: Long,
    val productId: Long,
    val processId: Long,
    val programDescription: String? = null,
    val preparationItems: List<String>,
    val preparationDescription: String,
    val expectedAt: String? = null,
    val remark: String? = null
)

/** 确认准备完成并派发，仅适用于尚未首次派发的待准备单。 */
@Serializable
data class DebugPublishRequest(
    val requestId: String,
    val orderNo: String,
    val businessVersion: Int,
    val preparationItems: List<String>? = null,
    val preparationDescription: String? = null,
    val assignType: String,
    val assigneeId: Long? = null,
    val remark: String? = null
)

/** 处理现场反馈并原单重派。 */
@Serializable
data class DebugReissueRequest(
    val requestId: String,
    val orderNo: String,
    val businessVersion: Int,
    val feedbackNo: String,
    val preparationItems: List<String>? = null,
    val resolutionDescription: String,
    val assignType: String,
    val assigneeId: Long? = null,
    val remark: String? = null
)

/** 调试接单。 */
@Serializable
data class DebugAcceptRequest(
    val requestId: String,
    val orderNo: String,
    val dispatchNo: Int,
    val businessVersion: Int
)

/** 现场准备不足反馈。 */
@Serializable
data class DebugFeedbackRequest(
    val requestId: String,
    val orderNo: String,
    val dispatchNo: Int,
    val roundNo: Int,
    val businessVersion: Int,
    val items: List<String>,
    val description: String
)

/** 提交送检。 */
@Serializable
data class DebugSubmitRequest(
    val requestId: String,
    val orderNo: String,
    val dispatchNo: Int,
    val roundNo: Int,
    val businessVersion: Int,
    val description: String? = null
)

/** 领取待检。 */
@Serializable
data class DebugClaimRequest(
    val requestId: String,
    val orderNo: String,
    val roundNo: Int,
    val businessVersion: Int
)

/** 检验判定。不合格至少提交一条完整尺寸明细。 */
@Serializable
data class DebugInspectRequest(
    val requestId: String,
    val orderNo: String,
    val roundNo: Int,
    val businessVersion: Int,
    val result: String,
    val defects: List<DebugDefectRequest> = emptyList(),
    val remark: String? = null
)

/** 不合格尺寸明细行，三字段必须完整。 */
@Serializable
data class DebugDefectRequest(
    val dimensionName: String,
    val standard: String,
    val measured: String
)

/** 调试单作废。 */
@Serializable
data class DebugVoidRequest(
    val requestId: String,
    val orderNo: String,
    val businessVersion: Int,
    val reason: String
)

/** 追加判错纠错轮。 */
@Serializable
data class DebugCorrectionRequest(
    val requestId: String,
    val orderNo: String,
    val businessVersion: Int,
    val relatedRoundNo: Int,
    val correctionType: String,
    val reason: String
)

/** 调试单详情请求。 */
@Serializable
data class DebugDetailRequest(
    val orderNo: String
)

/** 调试单列表筛选条件。日期字段为 LocalDate，格式 yyyy-MM-dd。 */
@Serializable
data class DebugQueryBody(
    val status: String? = null,
    val preparationStatus: String? = null,
    val machineId: Long? = null,
    val lineId: Long? = null,
    val productId: Long? = null,
    val processId: Long? = null,
    val assigneeId: Long? = null,
    val keyword: String? = null,
    val dispatchedFrom: String? = null,
    val dispatchedTo: String? = null,
    val createdFrom: String? = null,
    val createdTo: String? = null,
    val excludeWaitAccept: Boolean? = null,
    val product: String? = null,
    val process: String? = null,
    val machine: String? = null
)

/** 待检池筛选条件。claimState 取 UNCLAIMED / MINE / ALL。 */
@Serializable
data class InspectionPoolBody(
    val orderNo: String? = null,
    val productId: Long? = null,
    val processId: Long? = null,
    val machineId: Long? = null,
    val claimState: String? = null,
    val submittedFrom: String? = null,
    val submittedTo: String? = null,
    val product: String? = null,
    val process: String? = null,
    val machine: String? = null
)

// ---------------------------------------------------------------------------
// 维修线动作
// ---------------------------------------------------------------------------

/** 报修派工。设备必填 machineId，检具必填 fixtureAssetId 与 station。 */
@Serializable
data class RepairCreateRequest(
    val requestId: String,
    val objectType: String,
    val machineId: Long? = null,
    val fixtureAssetId: Long? = null,
    val objectName: String? = null,
    val objectCode: String? = null,
    val station: String? = null,
    val faultDescription: String,
    val faultType: String? = null,
    val urgency: String? = null,
    val expectedAt: String? = null,
    val remark: String? = null,
    val assignType: String,
    val assigneeId: Long? = null,
    val scheduleId: Long? = null,
    val relatedRepairNo: String? = null
)

/** 确认接单同时记录本人收到和承接，开工单独登记。 */
@Serializable
data class RepairAcceptRequest(
    val requestId: String,
    val repairNo: String,
    val businessVersion: Int
)

/** 请求主任到场确认。 */
@Serializable
data class RepairRequestConfirmRequest(
    val requestId: String,
    val repairNo: String,
    val roundNo: Int,
    val businessVersion: Int,
    val remark: String? = null
)

/** 主任维修确认。返工必须填写原因。 */
@Serializable
data class RepairConfirmRequest(
    val requestId: String,
    val repairNo: String,
    val roundNo: Int,
    val businessVersion: Int,
    val result: String,
    val reason: String? = null
)

/** 维修单作废。 */
@Serializable
data class RepairVoidRequest(
    val requestId: String,
    val repairNo: String,
    val businessVersion: Int,
    val reason: String,
    val relatedRepairNo: String? = null
)

/** 待料恢复维修。仍有未领物料时必须说明原因。 */
@Serializable
data class RepairResumeRequest(
    val requestId: String,
    val repairNo: String,
    val roundNo: Int,
    val businessVersion: Int,
    val reason: String
)

/** 维修单详情请求。 */
@Serializable
data class RepairDetailRequest(
    val repairNo: String
)

/** 维修单列表筛选条件。日期字段为 LocalDate。 */
@Serializable
data class RepairQueryBody(
    val status: String? = null,
    val objectType: String? = null,
    val machineId: Long? = null,
    val fixtureAssetId: Long? = null,
    val faultType: String? = null,
    val assigneeId: Long? = null,
    val urgency: String? = null,
    val keyword: String? = null,
    val dispatchedFrom: String? = null,
    val dispatchedTo: String? = null,
    val excludeWaitAccept: Boolean? = null,
    val personalScope: String? = null
)

// ---------------------------------------------------------------------------
// 采购支线动作
// ---------------------------------------------------------------------------

/** 采购申请与驳回后新版本重提。 */
@Serializable
data class PurchaseApplyRequest(
    val requestId: String,
    val repairNo: String,
    val roundNo: Int,
    val previousPurchaseNo: String? = null,
    val items: List<PurchaseItemRequest>,
    val remark: String? = null
)

/** 采购物品明细行。数量必须为正数且最多保留 3 位小数。 */
@Serializable
data class PurchaseItemRequest(
    val name: String,
    val specification: String,
    val quantity: Double,
    val unit: String? = null,
    val purpose: String
)

/** 采购任一审批。驳回必须填写原因。 */
@Serializable
data class PurchaseApproveRequest(
    val requestId: String,
    val purchaseNo: String,
    val businessVersion: Int,
    val result: String,
    val reason: String? = null
)

/** 登记采购。 */
@Serializable
data class PurchaseProcureRequest(
    val requestId: String,
    val purchaseNo: String,
    val businessVersion: Int,
    val description: String? = null
)

/** 登记到货。该版本必须已上传至少一张到货凭证。 */
@Serializable
data class PurchaseArriveRequest(
    val requestId: String,
    val purchaseNo: String,
    val businessVersion: Int,
    val remark: String? = null
)

/** 确认领用。只能由原申请维修员本人确认。 */
@Serializable
data class PurchaseReceiveRequest(
    val requestId: String,
    val purchaseNo: String,
    val businessVersion: Int,
    val remark: String? = null
)

/** 采购详情请求。 */
@Serializable
data class PurchaseDetailRequest(
    val purchaseNo: String
)

/** 采购列表筛选条件。日期字段为 LocalDate。 */
@Serializable
data class PurchaseQueryBody(
    val status: String? = null,
    val repairNo: String? = null,
    val groupNo: String? = null,
    val requesterId: Long? = null,
    val itemKeyword: String? = null,
    val keyword: String? = null,
    val submittedFrom: String? = null,
    val submittedTo: String? = null,
    val latestOnly: Boolean? = null
)

// ---------------------------------------------------------------------------
// 消息与待办
// ---------------------------------------------------------------------------

/** 站内消息筛选条件。时间字段为 LocalDateTime，格式 yyyy-MM-ddTHH:mm:ss。 */
@Serializable
data class MessageQueryBody(
    val type: String? = null,
    val read: Boolean? = null,
    val bizNo: String? = null,
    val createdFrom: String? = null,
    val createdTo: String? = null
)

/** 待办筛选条件。 */
@Serializable
data class TodoQueryBody(
    val type: String? = null,
    val status: String? = null,
    val bizType: String? = null,
    val bizNo: String? = null,
    val createdFrom: String? = null,
    val createdTo: String? = null
)

/** 消息已读回执。 */
@Serializable
data class MessageReadRequest(
    val messageNos: List<String>
)
