package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.DebugPublishRequest
import com.scxd.gig.app.data.model.DebugReissueRequest
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserVo

/** 新建、待准备派发和反馈重派共用同一候选范围。 */
internal fun List<UserAccountDto>.debugCandidates(user: UserVo): List<UserAccountDto> = filter {
    it.id != null && it.enabled == true && Roles.DEBUGGER in it.roles &&
        user.factoryId != null && it.factoryId == user.factoryId &&
        user.workshopId != null && it.workshopId == user.workshopId
}

/** 只统计派发必备条件，选填项不改变分母或已确认数量。 */
internal fun Set<DebugPreparationItem>.confirmationProgress(): String {
    val required = DebugPreparationItem.required
    return "必选 ${required.count { it in this }}/${required.size}"
}

/** 必备条件齐全时按页面顺序提交实际勾选项，不替主任补勾其他物品。 */
internal fun Set<DebugPreparationItem>.confirmedItems(): List<String>? {
    if (!containsAll(DebugPreparationItem.required)) return null
    return DebugPreparationItem.entries.filter { it in this }.map { it.label }
}

/** 派发弹窗与原单上的准备确认合并成一次提交，不能从旧批次或历史反馈推断已完成。 */
internal data class DebugDispatchForm(
    val readyItems: Set<DebugPreparationItem>,
    val assignType: String,
    val assigneeId: Long?,
    val description: String,
    val remark: String?
) {
    /** 指定派发必须选人，随机派发不携带旧选择。 */
    private val validAssignment: Boolean
        get() = assignType == "RANDOM" || (assignType == "DESIGNATED" && assigneeId != null)

    fun publishRequest(orderNo: String, version: Int): DebugPublishRequest? {
        if (!validAssignment) return null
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
        if (!validAssignment || feedbackNo.isBlank() || description.isBlank()) return null
        return DebugReissueRequest(
            requestId = "", orderNo = orderNo, businessVersion = version, feedbackNo = feedbackNo,
            preparationItems = confirmed, resolutionDescription = description.trim(),
            assignType = assignType, assigneeId = assigneeId.takeIf { assignType == "DESIGNATED" },
            remark = remark?.trim()?.ifEmpty { null }
        )
    }
}
