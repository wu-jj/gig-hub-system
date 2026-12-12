package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.data.model.DebugPublishRequest
import com.scxd.gig.app.data.model.DebugReissueRequest

/** 已就绪项目按工单固定顺序入库，现场反馈和待准备缺项沿用旧接口的缺项名称。 */
internal fun Set<DebugPreparationItem>.confirmedItems(): List<String>? {
    if (!containsAll(DebugPreparationItem.entries)) return null
    return sortedBy { it.ordinal }.map { it.label }
}

/** 派发弹窗与原单上的准备确认合并成一次提交，不能从旧批次或历史反馈推断已完成。 */
internal data class DebugDispatchForm(
    val readyItems: Set<DebugPreparationItem>,
    val assignType: String,
    val assigneeId: Long?,
    val description: String,
    val remark: String?
) {
    fun publishRequest(orderNo: String, version: Int): DebugPublishRequest? {
        val confirmed = readyItems.confirmedItems() ?: return null
        return DebugPublishRequest(
            requestId = "", orderNo = orderNo, businessVersion = version,
            preparationItems = confirmed, preparationDescription = description.trim().ifBlank { null },
            assignType = assignType, assigneeId = assigneeId.takeIf { assignType == "DESIGNATED" },
            remark = remark?.trim()?.ifEmpty { null }
        )
    }

    fun reissueRequest(orderNo: String, version: Int, feedbackNo: String): DebugReissueRequest? {
        val confirmed = readyItems.confirmedItems() ?: return null
        if (feedbackNo.isBlank() || description.isBlank()) return null
        return DebugReissueRequest(
            requestId = "", orderNo = orderNo, businessVersion = version, feedbackNo = feedbackNo,
            preparationItems = confirmed, resolutionDescription = description.trim(),
            assignType = assignType, assigneeId = assigneeId.takeIf { assignType == "DESIGNATED" },
            remark = remark?.trim()?.ifEmpty { null }
        )
    }
}
