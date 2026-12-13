package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.UserVo

internal data class DebugActions(
    val accept: Boolean = false,
    val feedback: Boolean = false,
    val submit: Boolean = false,
    val claim: Boolean = false,
    val inspect: Boolean = false,
    val publish: Boolean = false,
    val reissue: Boolean = false,
    val voidOrder: Boolean = false,
    val correction: Boolean = false,
    val stationPhoto: Boolean = false,
    val productPhoto: Boolean = false,
    val feedbackPhoto: Boolean = false,
    val evidencePhoto: Boolean = false,
    val supplement: Boolean = false
)

/** 根据当前阶段、轮次、操作人和权限显示调试详情的动作入口。 */
internal fun computeDebugActions(detail: DebugOrderDetailDto, user: UserVo?): DebugActions {
    val order = detail.order ?: return DebugActions()
    val status = order.status
    val me = user?.userId
    val roundNo = order.currentRoundNo
    val currentRound = roundNo?.let { number -> detail.rounds.firstOrNull { it.roundNo == number } }
    val isAssignee = me != null && order.currentAssigneeId == me && user.hasRole(Roles.DEBUGGER)
    val currentDispatch = order.currentDispatchNo
    val executionRound = currentRound != null && currentDispatch != null &&
        currentRound.submittedAt == null && currentRound.inspectionResult == null
    val executionStatus = status == "DEBUGGING" || status == "REWORKING"
    val feedbackAllowed = isAssignee && executionRound && (status == "WAIT_ACCEPT" || executionStatus)
    val inspectionRound = currentRound?.takeIf {
        status == "WAIT_INSPECT" && it.submittedAt != null && it.inspectionResult == null
    }
    val canInspectRound = me != null && user.hasRole(Roles.INSPECTOR) && inspectionRound != null
    val isInspecting = canInspectRound && inspectionRound?.claimedBy == me
    val unhandledFeedback = detail.feedbacks.firstOrNull { it.handled == false }
    val hasPerm = { code: Long -> user?.hasPermission(code) == true }
    val canUpload = hasPerm(Perm.ATTACHMENT_UPLOAD)

    return DebugActions(
        accept = hasPerm(Perm.DEBUG_ACCEPT) && status == "WAIT_ACCEPT" &&
            isAssignee && currentDispatch != null,
        feedback = hasPerm(Perm.DEBUG_FEEDBACK) && feedbackAllowed,
        submit = hasPerm(Perm.DEBUG_SUBMIT) && isAssignee && executionStatus && executionRound,
        claim = hasPerm(Perm.DEBUG_CLAIM) && canInspectRound && inspectionRound?.claimedBy == null,
        inspect = hasPerm(Perm.DEBUG_INSPECT) && isInspecting,
        publish = hasPerm(Perm.DEBUG_PUBLISH) && status == "PENDING_PREP" &&
            order.firstDispatchedAt == null,
        reissue = hasPerm(Perm.DEBUG_REISSUE) && status == "PENDING_PREP" && unhandledFeedback != null,
        voidOrder = hasPerm(Perm.DEBUG_VOID) && status != "QUALIFIED" && status != "VOIDED",
        correction = hasPerm(Perm.DEBUG_CORRECTION) && status == "QUALIFIED" &&
            detail.rounds.any { !it.inspectionResult.isNullOrBlank() },
        stationPhoto = canUpload && isAssignee && executionStatus && executionRound &&
            !order.machineCode.isNullOrBlank(),
        productPhoto = canUpload && isAssignee && executionStatus && executionRound,
        feedbackPhoto = canUpload && feedbackAllowed,
        evidencePhoto = canUpload && isInspecting && detail.confirmedDebugPhotos().none {
            it.stage == STAGE_EVIDENCE && it.roundNo == roundNo
        },
        supplement = canUpload && detail.attachments.isNotEmpty() && status != "VOIDED"
    )
}

/** 产品照按轮次，首次执行轮的工位照按派发批次检查。 */
internal fun missingDebugPhotos(detail: DebugOrderDetailDto): List<String> {
    val order = detail.order ?: return emptyList()
    val roundNo = order.currentRoundNo ?: return emptyList()
    val reason = detail.rounds.firstOrNull { it.roundNo == roundNo }?.reasonType
    val firstRound = reason == "FIRST" || (reason == null && roundNo == 1)
    val confirmed = detail.confirmedDebugPhotos()
    return buildList {
        if (firstRound && confirmed.none { it.stage == STAGE_STATION && it.dispatchNo == order.currentDispatchNo }) {
            add("工位照")
        }
        if (confirmed.none { it.stage == STAGE_PRODUCT && it.roundNo == roundNo }) {
            add("产品完工照")
        }
    }
}

private fun DebugOrderDetailDto.confirmedDebugPhotos() = attachments.filter {
    it.bizType == "DEBUG" && it.syncStatus == "CONFIRMED"
}

/** 调试接单即进入作业，返工也回到作业节点。未识别或作废的状态不虚构办理进度。 */
internal fun debugStep(status: String?): Int = when (status) {
    "PENDING_PREP" -> 0
    "WAIT_ACCEPT" -> 1
    "DEBUGGING", "REWORKING" -> 3
    "WAIT_INSPECT" -> 4
    "QUALIFIED" -> 5
    else -> -1
}
