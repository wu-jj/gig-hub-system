package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.UserVo

/** 枚举名即服务端办理动作。未知动作默认隐藏，确认接单、验收和报完工仍走各自的原接口。 */
internal enum class RepairAction(val label: String) {
    ACCEPT("确认接单"),
    ACCEPT_HELPER("确认协作"),
    START("开始维修"),
    DECLINE("已收到，无法承接"),
    REQUEST_CONFIRM("维修完成"),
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
    val arrivalPhoto: Boolean = false,
    val completionPhoto: Boolean = false,
    val confirmPhoto: Boolean = false,
    val originals: List<AttachmentDto> = emptyList()
) {
    fun isDirect(action: RepairAction): Boolean = when (action) {
        RepairAction.DECLINE, RepairAction.START, RepairAction.ASSIST,
        RepairAction.HANDOVER, RepairAction.ACCEPT_HELPER -> true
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
    val canUpload = user.hasPermission(Perm.ATTACHMENT_UPLOAD)
    val current = isAssignee && roundNo != null
    val active = order.status !in setOf("SUCCESS", "VOIDED")
    val repairing = order.status == "REPAIRING"
    val actions = RepairAction.entries.filter { action ->
        action.name in detail.availableActions && when {
            action == RepairAction.REQUEST_CONFIRM -> current && missing.isEmpty() && !hasOpenWait
            action.requiresIssue -> detail.issuesFor(action).isNotEmpty()
            action == RepairAction.END_HELPER -> detail.helpers.isNotEmpty()
            else -> true
        }
    }
    val canReport = canUpload && active && user.hasPermission(Perm.REPAIR_CREATE) &&
        user.hasRole(Roles.WORKSHOP_DIRECTOR) && order.workshopId == user.workshopId
    val canConfirm = canUpload && RepairAction.CONFIRM in actions
    // 原照的上传人、工单轮次及当前阶段权限须同时匹配，协作只读不显示补拍入口。
    val originals = detail.attachments.filter { photo ->
        active && canUpload && photo.uploaderId == me && photo.roundNo == roundNo && when (photo.stage) {
            STAGE_FAULT -> canReport
            STAGE_CONFIRM -> canConfirm
            STAGE_ARRIVAL -> current && repairing
            STAGE_COMPLETION -> current && repairing && !hasOpenWait && "到岗照" !in missing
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
        arrivalPhoto = canUpload && current && repairing,
        completionPhoto = canUpload && current && repairing && "到岗照" !in missing && !hasOpenWait,
        confirmPhoto = canConfirm,
        originals = originals
    )
}

/** 固定操作区只挑选已授权的主要动作，未选中的动作继续在单内办理。 */
internal val RepairActions.primary: RepairAction?
    get() = actions.firstOrNull {
        it in setOf(RepairAction.ACCEPT, RepairAction.ACCEPT_HELPER, RepairAction.START,
            RepairAction.REQUEST_CONFIRM, RepairAction.CONFIRM)
    }

/** 到岗和完工由本轮照片确定；手动开工或代登记不代表已经拍到岗照。 */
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
