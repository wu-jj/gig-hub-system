package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.UserVo

/** 枚举名即服务端办理动作。未知动作默认隐藏，确认接单、验收和报完工仍走各自的原接口。 */
internal enum class RepairAction(val label: String) {
    ACCEPT("确认接单"),
    ACCEPT_HELPER("确认协作"),
    DECLINE("已收到，无法承接"),
    REQUEST_CONFIRM("通知主任到场确认"),
    ASSIST("申请协助"),
    HANDOVER("发起交接"),
    TAKE_OVER("介入接管"),
    CONFIRM("维修验收"),
    PROXY_START("代登记处理中"),
    RESUME("恢复处理中"),
    REASSIGN("改派人员或班次"),
    ADD_HELPER("安排协作"),
    END_HELPER("结束协作"),
    APPROVE_HELPER("同意协作"),
    REJECT_HELPER("驳回协作"),
    RESOLVE_HELPER("处理协作异常"),
    CORRECT("误验收纠错"),
    VOID("作废维修单");

    val requiresCandidate: Boolean get() = this == REASSIGN || this == ADD_HELPER || this == CORRECT
    val requiresIssue: Boolean get() = this == APPROVE_HELPER || this == REJECT_HELPER || this == RESOLVE_HELPER
}

/** 操作区的衍生数据。工人无需填写协调原因，领导代办和处置须另行说明。 */
internal data class RepairActions(
    val actions: List<RepairAction> = emptyList(),
    val ownCollaboration: Boolean = false,
    val resumePurchase: Boolean = false,
    val applyPurchase: Boolean = false,
    val faultPhoto: Boolean = false,
    val missingPhotoAssignment: Boolean = false,
    val arrivalPhoto: Boolean = false,
    val completionPhoto: Boolean = false,
    val confirmPhoto: Boolean = false,
    val originals: List<AttachmentDto> = emptyList()
) {
    fun isDirect(action: RepairAction): Boolean = when (action) {
        RepairAction.DECLINE, RepairAction.ASSIST,
        RepairAction.ACCEPT_HELPER -> true
        RepairAction.END_HELPER -> ownCollaboration
        else -> false
    }
}

internal val RepairOrderDetailDto.helpers
    get() = assignments.filter { it.participantRole == "HELPER" && it.endedAt == null && it.status in setOf("WAIT_APPROVAL", "PENDING", "ACTIVE") }

/** 协作拒接与跨车间审批可以同时存在，按每条异常的实时授权单独筛选。 */
internal fun RepairOrderDetailDto.issuesFor(action: RepairAction) = when (action) {
    RepairAction.RESOLVE_HELPER -> exceptions.filter { it.status == "OPEN" && it.canResolve }
    RepairAction.APPROVE_HELPER, RepairAction.REJECT_HELPER -> approvals
    else -> emptyList()
}

internal val RepairOrderDetailDto.approvals
    get() = exceptions.filter { it.exceptionType == "HELPER_APPROVAL" && it.status == "OPEN" && it.canApprove }

/** 当前批次必须已生效，旧接口缺少序号时不可拿数据库主键代替。 */
internal val RepairOrderDetailDto.workerPhotoBatch: Int?
    get() = currentMain?.takeIf { it.status == "ACTIVE" }?.assignmentNo?.takeIf { it > 0 }

/**
 * 只呈现详情接口授予当前人的动作。照片凭证必须属于当前轮，代登记开工不等于上传过到岗照。
 * 采购和附件仍按各自的权限、主修人和当前阶段控制。
 */
internal fun repairActions(detail: RepairOrderDetailDto, user: UserVo?): RepairActions {
    val order = detail.order ?: return RepairActions()
    val me = user?.userId ?: return RepairActions()
    val roundNo = order.currentRoundNo
    val isAssignee = order.assigneeId == me
    val missing = missingRepairPhotos(detail.attachments, roundNo)
    val hasOpenWait = detail.waitRecords.any { it.open }
    // 跨车间的升级经办人仍可按授权验收，但现场照片仅由本车间有上传权的人员提交。
    val canUpload = user.hasPermission(Perm.ATTACHMENT_UPLOAD) && !user.hasRole(Roles.ADMIN) &&
        user.workshopId != null && user.workshopId == order.workshopId
    val current = isAssignee && roundNo != null && user.hasRole(Roles.REPAIRER)
    val active = order.status !in setOf("SUCCESS", "VOIDED")
    val repairing = order.status == "REPAIRING"
    // 沿用服务端对主修批次的开工授权，拍照或本地入队都不单独提交 START。
    val canStart = (order.status == "ACCEPTED" || order.status == "REWORKING") &&
        "START" in detail.availableActions
    val workerPhoto = canUpload && current && (canStart || repairing)
    // 同轮交接后，新主修仍需拍到岗照开工。已确认的照片只能从补拍入口追加。
    val needsArrival = workerPhoto && (canStart || "到岗照" in missing)
    val needsCompletion = workerPhoto && repairing && missing == listOf("完工照") && !hasOpenWait
    val batch = detail.workerPhotoBatch
    // 旧版原照没有批次号，只能在同人同轮只有一条主修记录时补拍。
    val singleMain = detail.assignments.count {
        it.participantRole == "MAIN" && it.employeeId == me && it.roundNo == roundNo
    } == 1
    val actions = RepairAction.entries.filter { action ->
        action.name in detail.availableActions && when {
            // 主修接单后不能再拒接。协作人仍按自己的未确认回执办理，不受主修进度影响。
            action == RepairAction.DECLINE -> (isAssignee && order.status == "WAIT_ACCEPT") ||
                detail.helpers.any { it.employeeId == me && it.status == "PENDING" && it.roundNo == roundNo }
            action == RepairAction.REQUEST_CONFIRM -> repairing && current && missing.isEmpty() && !hasOpenWait
            action == RepairAction.CONFIRM -> order.status == "WAIT_CONFIRM" && roundNo != null
            action.requiresIssue -> detail.issuesFor(action).isNotEmpty()
            action == RepairAction.END_HELPER -> detail.helpers.isNotEmpty()
            else -> true
        }
    }
    val canReport = canUpload && active && user.hasPermission(Perm.REPAIR_CREATE) && user.hasRole(Roles.WORKSHOP_DIRECTOR)
    val canConfirm = canUpload && RepairAction.CONFIRM in actions
    // 原照的上传人、工单轮次及当前阶段权限须同时匹配，协作只读不显示补拍入口。
    val originals = detail.attachments.filter { photo ->
        active && canUpload && photo.uploaderId == me && photo.roundNo == roundNo && when (photo.stage) {
            STAGE_FAULT -> canReport
            STAGE_CONFIRM -> canConfirm
            STAGE_ARRIVAL, STAGE_COMPLETION -> current && repairing && batch != null &&
                (photo.dispatchNo == batch || photo.dispatchNo == null && singleMain) &&
                (photo.stage == STAGE_ARRIVAL || !hasOpenWait && "到岗照" !in missing)
            else -> false
        }
    }
    return RepairActions(
        actions = actions,
        ownCollaboration = detail.helpers.any { it.employeeId == me && it.status == "ACTIVE" },
        resumePurchase = user.hasPermission(Perm.REPAIR_RESUME) && current && order.status == "PURCHASING" && hasOpenWait,
        applyPurchase = user.hasPermission(Perm.PURCHASE_APPLY) && current &&
            (repairing || order.status == "PURCHASING") && missing == listOf("完工照"),
        faultPhoto = canReport,
        // 旧服务可能同时缺少车间和派工序号，仍提示本人刷新，不能提交无批次照片。
        missingPhotoAssignment = batch == null && current && user.hasPermission(Perm.ATTACHMENT_UPLOAD) &&
            (canStart || (repairing && missing.isNotEmpty() && !hasOpenWait)),
        arrivalPhoto = needsArrival && batch != null,
        completionPhoto = needsCompletion && batch != null,
        confirmPhoto = canConfirm,
        originals = originals
    )
}

/** 重拍只沿用仍在本人权限范围内的原阶段。交接后即使轮次不变，也不能替旧派次重拍。 */
internal fun RepairActions.canRetake(record: PendingPhotoEntity, detail: RepairOrderDetailDto): Boolean {
    val order = detail.order ?: return false
    if (record.bizType != "REPAIR" || record.bizNo != order.repairNo || record.roundNo == null ||
        record.roundNo != order.currentRoundNo) return false
    return when (record.stage) {
        STAGE_ARRIVAL -> arrivalPhoto && record.dispatchNo == detail.workerPhotoBatch &&
            record.machineCode == order.machineCode
        STAGE_COMPLETION -> completionPhoto && record.dispatchNo == detail.workerPhotoBatch
        STAGE_FAULT -> faultPhoto
        STAGE_CONFIRM -> confirmPhoto
        STAGE_SUPPLEMENT -> originals.any {
            it.attachmentNo == record.relatedOriginalNo && it.dispatchNo == record.dispatchNo &&
                (it.stage != STAGE_ARRIVAL || record.machineCode == order.machineCode)
        }
        else -> false
    }
}

/** 固定操作区在接单后提供交接入口，不用到岗照片判断是否已接单。 */
internal fun RepairActions.showHandover(orderStatus: String?): Boolean =
    orderStatus in setOf("ACCEPTED", "REWORKING") && RepairAction.HANDOVER in actions

/** 固定操作区只挑选已授权的主要动作，未选中的动作继续在单内办理。 */
internal val RepairActions.primary: RepairAction?
    get() = actions.firstOrNull {
        it in setOf(RepairAction.ACCEPT, RepairAction.ACCEPT_HELPER,
            RepairAction.REQUEST_CONFIRM, RepairAction.CONFIRM)
    }

/** 到岗和完工由本轮照片确定；旧版手动开工或代登记不代表已经拍到岗照。 */
internal fun RepairOrderDetailDto.repairStep(): Int {
    val ticket = order ?: return -1
    return when (ticket.status) {
        "WAIT_ACCEPT" -> 0
        "ACCEPTED", "REWORKING" -> 1
        "REPAIRING", "PURCHASING", "WAIT_HANDOVER", "WAIT_COORDINATION" -> {
            val missing = missingRepairPhotos(attachments, ticket.currentRoundNo)
            when {
                missing.isEmpty() -> 3
                "到岗照" !in missing -> 2
                ticket.acceptedAt != null || ticket.status == "REPAIRING" -> 1
                else -> 0
            }
        }
        "WAIT_CONFIRM" -> 4
        "SUCCESS" -> 5
        else -> -1
    }
}
