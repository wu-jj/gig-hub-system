package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 采购版本单列表与主单。 */
@Serializable
data class PurchaseOrderDto(
    val purchaseNo: String? = null,
    val groupNo: String? = null,
    val version: Int? = null,
    val previousPurchaseNo: String? = null,
    val repairNo: String? = null,
    val factoryId: Long? = null,
    val workshopId: Long? = null,
    val status: String? = null,
    val requesterId: Long? = null,
    val requesterSnapshot: String? = null,
    /** 主修人变更后，原申请人记录不变，当前领用人随主修转移。 */
    val currentReceiverId: Long? = null,
    val submittedAt: String? = null,
    val approvalResult: String? = null,
    val approvalReason: String? = null,
    val approvalBy: Long? = null,
    val approvalSnapshot: String? = null,
    val approvalAt: String? = null,
    val procuringBy: Long? = null,
    val procuringSnapshot: String? = null,
    val procuringAt: String? = null,
    val procuringDescription: String? = null,
    val arrivedBy: Long? = null,
    val arrivedSnapshot: String? = null,
    val arrivedAt: String? = null,
    val receivedBy: Long? = null,
    val receivedSnapshot: String? = null,
    val receivedAt: String? = null,
    val businessVersion: Int? = null,
    val itemCount: Int? = null,
    val itemSummary: String? = null,
    val groupDate: String? = null,
    val groupBy: String? = null
)

/** 采购版本单详情。 */
@Serializable
data class PurchaseOrderDetailDto(
    val order: PurchaseOrderDto? = null,
    val items: List<PurchaseItemDto> = emptyList(),
    val versions: List<PurchaseOrderDto> = emptyList(),
    val attachments: List<AttachmentDto> = emptyList(),
    val events: List<AuditDto> = emptyList(),
    /** 旧服务未返回动作时仍按本地角色和状态判断，空列表表示服务端明确不允许办理。 */
    val managementActions: List<String>? = null
)

/** 采购物品明细。quantity 由后端 BigDecimal 输出，这里按文本保留原始精度。 */
@Serializable
data class PurchaseItemDto(
    val seq: Int? = null,
    val name: String? = null,
    val specification: String? = null,
    @Serializable(with = DecimalTextSerializer::class)
    val quantity: String? = null,
    val unit: String? = null,
    val purpose: String? = null
)

/** 采购支线写动作结果。 */
@Serializable
data class PurchaseActionResult(
    val purchaseNo: String? = null,
    val groupNo: String? = null,
    val version: Int? = null,
    val repairNo: String? = null,
    val status: String? = null,
    val businessVersion: Int? = null,
    val repairStatus: String? = null,
    val operationNo: String? = null,
    val occurredAt: String? = null
)
