package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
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
    val evidenceUploaded: Boolean = false,
    val supplementOriginals: List<AttachmentDto> = emptyList()
) {
    val supplement: Boolean get() = supplementOriginals.isNotEmpty()
}

/** 根据当前阶段、轮次、操作人和权限显示调试详情的动作入口。 */
internal fun computeDebugActions(
    detail: DebugOrderDetailDto,
    user: UserVo?,
    pending: List<PendingPhotoEntity> = emptyList()
): DebugActions {
    val order = detail.order ?: return DebugActions()
    val status = order.status
    val me = user?.userId ?: return DebugActions()
    if (user.factoryId == null || user.workshopId == null ||
        user.factoryId != order.factoryId || user.workshopId != order.workshopId
    ) return DebugActions()
    val director = user.hasRole(Roles.WORKSHOP_DIRECTOR) && !user.hasRole(Roles.ADMIN)
    val roundNo = order.currentRoundNo
    val currentRound = roundNo?.let { number -> detail.rounds.firstOrNull { it.roundNo == number } }
    val isAssignee = order.currentAssigneeId == me && user.hasRole(Roles.DEBUGGER)
    val currentDispatch = order.currentDispatchNo
    val executionRound = currentRound != null && currentDispatch != null &&
        currentRound.submittedAt == null && currentRound.inspectionResult == null
    val executionStatus = status == "DEBUGGING" || status == "REWORKING"
    val feedbackAllowed = isAssignee && user.hasPermission(Perm.DEBUG_FEEDBACK) &&
        executionRound && (status == "WAIT_ACCEPT" || executionStatus)
    val inspectionRound = currentRound?.takeIf {
        status == "WAIT_INSPECT" && !it.submittedAt.isNullOrBlank() && it.inspectionResult == null &&
            currentDispatch != null && it.dispatchNo == currentDispatch
    }
    val canInspectRound = user.hasRole(Roles.INSPECTOR) && inspectionRound != null
    val isInspecting = canInspectRound && inspectionRound?.claimedBy == me
    val unhandledFeedback = detail.feedbacks.firstOrNull { it.handled == false }
    val hasPerm = { code: Long -> user.hasPermission(code) }
    val canUpload = hasPerm(Perm.ATTACHMENT_UPLOAD)
    val executionPhoto = canUpload && isAssignee && executionStatus && executionRound
    val needsStation = needsStationPhoto(currentRound?.reasonType, roundNo)

    // 离线工位照允许继续拍摄，不能作为已送达服务器的凭证。
    val stationReady = executionPhoto && (!needsStation || "工位照" !in missingDebugPhotos(detail) ||
        pending.any {
            it.syncStatus in PendingPhotoEntity.RETRYABLE && it.stage == STAGE_STATION &&
                it.bizType == "DEBUG" && it.bizNo == order.orderNo && it.ownerUserId == me &&
                it.roundNo == roundNo && it.dispatchNo == currentDispatch &&
                !order.machineCode.isNullOrBlank() && it.machineCode?.trim() == order.machineCode.trim()
        })

    // 重派可能沿用轮次，以主单当前派次为准。送检后仍允许原调试员追加作业凭证。
    val canSupplementWork = executionPhoto || (canUpload && isAssignee && inspectionRound != null)
    val supplementOriginals = if (canUpload && isAssignee && !order.orderNo.isNullOrBlank() &&
        currentDispatch != null && roundNo != null
    ) {
        detail.confirmedDebugPhotos().filter { photo ->
            photo.bizNo == order.orderNo && photo.uploaderId == me &&
                photo.dispatchNo == currentDispatch && photo.roundNo == roundNo &&
                !photo.attachmentNo.isNullOrBlank() && photo.relatedOriginalNo.isNullOrBlank() &&
                when (photo.stage) {
                    STAGE_STATION -> canSupplementWork && needsStation && !order.machineCode.isNullOrBlank() &&
                        photo.machineCode?.trim() == order.machineCode.trim()
                    STAGE_PRODUCT -> canSupplementWork
                    STAGE_FEEDBACK -> feedbackAllowed
                    // 检验佐证每轮至多一张，判后纠错另开新轮。
                    else -> false
                }
        }
    } else emptyList()

    val evidenceUploaded = detail.confirmedDebugPhotos().any {
        it.stage == STAGE_EVIDENCE && it.roundNo == roundNo
    }
    return DebugActions(
        accept = hasPerm(Perm.DEBUG_ACCEPT) && status == "WAIT_ACCEPT" &&
            isAssignee && currentDispatch != null,
        feedback = feedbackAllowed,
        submit = hasPerm(Perm.DEBUG_SUBMIT) && isAssignee && executionStatus && executionRound,
        claim = hasPerm(Perm.DEBUG_CLAIM) && canInspectRound && inspectionRound?.claimedBy == null,
        inspect = hasPerm(Perm.DEBUG_INSPECT) && isInspecting,
        publish = director && unhandledFeedback == null && hasPerm(Perm.DEBUG_PUBLISH) && status == "PENDING_PREP" &&
            order.firstDispatchedAt == null && (currentDispatch ?: 0) == 0,
        reissue = director && hasPerm(Perm.DEBUG_REISSUE) && status == "PENDING_PREP" && unhandledFeedback != null,
        voidOrder = director && hasPerm(Perm.DEBUG_VOID) && status != "QUALIFIED" && status != "VOIDED",
        correction = hasPerm(Perm.DEBUG_CORRECTION) && status != "VOIDED" &&
            (status == "QUALIFIED" || !currentRound?.inspectionResult.isNullOrBlank()) &&
            detail.correctableRounds(user).isNotEmpty(),
        stationPhoto = executionPhoto && needsStation &&
            !order.machineCode.isNullOrBlank(),
        productPhoto = stationReady,
        feedbackPhoto = canUpload && feedbackAllowed,
        evidencePhoto = canUpload && isInspecting && !evidenceUploaded,
        evidenceUploaded = evidenceUploaded,
        supplementOriginals = supplementOriginals
    )
}

/** 纠错只可关联有结论的历史轮次，检验员只能选择本人判定的轮次。 */
internal fun DebugOrderDetailDto.correctableRounds(user: UserVo?) = rounds.filter { round ->
    user?.userId != null && !user.hasRole(Roles.ADMIN) && round.roundNo != null &&
        !round.inspectionResult.isNullOrBlank() && (user.hasRole(Roles.WORKSHOP_DIRECTOR) ||
        (user.hasRole(Roles.INSPECTOR) && round.inspectedBy == user.userId))
}

/** 重拍必须重新校验当前派发批次与阶段授权，检验佐证已确认后不可再拍。 */
internal fun DebugActions.canRetake(record: PendingPhotoEntity, order: DebugOrderDto): Boolean {
    if (record.bizType != "DEBUG" || record.bizNo != order.orderNo ||
        record.roundNo == null || record.roundNo != order.currentRoundNo ||
        record.dispatchNo == null || record.dispatchNo != order.currentDispatchNo) return false
    return when (record.stage) {
        STAGE_STATION -> stationPhoto && record.machineCode == order.machineCode
        STAGE_PRODUCT -> productPhoto
        STAGE_EVIDENCE -> evidencePhoto
        STAGE_FEEDBACK -> feedbackPhoto
        STAGE_SUPPLEMENT -> supplementOriginals.any { it.attachmentNo == record.relatedOriginalNo }
        else -> false
    }
}

private fun needsStationPhoto(reason: String?, roundNo: Int?) =
    reason == "FIRST" || (reason == null && roundNo == 1)

/** 重派可能不换轮次，按主单当前派次和执行人核对双照，首次执行还须核实工位机台。 */
internal fun missingDebugPhotos(detail: DebugOrderDetailDto): List<String> {
    val order = detail.order ?: return emptyList()
    val roundNo = order.currentRoundNo ?: return emptyList()
    val reason = detail.rounds.firstOrNull { it.roundNo == roundNo }?.reasonType
    val firstRound = needsStationPhoto(reason, roundNo)
    val confirmed = detail.confirmedDebugPhotos().filter {
        !order.orderNo.isNullOrBlank() && it.bizNo == order.orderNo && it.roundNo == roundNo &&
            order.currentDispatchNo != null && it.dispatchNo == order.currentDispatchNo &&
            order.currentAssigneeId != null && it.uploaderId == order.currentAssigneeId
    }
    val machine = order.machineCode?.trim()
    return buildList {
        if (firstRound && (machine.isNullOrBlank() ||
                confirmed.none { it.stage == STAGE_STATION && it.machineCode?.trim() == machine })) {
            add("工位照")
        }
        if (confirmed.none { it.stage == STAGE_PRODUCT }) {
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
