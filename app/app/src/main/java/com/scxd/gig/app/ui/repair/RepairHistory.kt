package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.AuditDto
import com.scxd.gig.app.data.model.RepairAssignmentDto
import com.scxd.gig.app.data.model.RepairExceptionDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.ui.common.LabeledValue
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.SectionDivider
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.Tone

internal val RepairAssignmentDto.displayLabel: String
    get() = employeeName?.takeIf { it.isNotBlank() } ?: "员工 $employeeId"

/** 只认主单指向的批次；同一人交接后再次接手时，旧记录仍留在历史中。 */
internal val RepairOrderDetailDto.currentMain: RepairAssignmentDto?
    get() {
        val current = order ?: return null
        return assignments.firstOrNull {
            it.id == current.currentAssignmentId && it.participantRole == "MAIN" &&
                (current.assigneeId == null || it.employeeId == current.assigneeId) &&
                (current.currentRoundNo == null || it.roundNo == null || it.roundNo == current.currentRoundNo)
        }
    }

internal fun RepairOrderDetailDto.focusAssignment(userId: Long?): RepairAssignmentDto? =
    helpers.firstOrNull {
        it.employeeId == userId && (order?.currentRoundNo == null || it.roundNo == null || it.roundNo == order.currentRoundNo)
    } ?: currentMain

internal fun RepairAssignmentDto.receiptTitle(userId: Long?): String = when {
    employeeId == userId -> "我的回执"
    participantRole == "HELPER" -> "协作回执"
    else -> "主修回执"
}

internal val RepairAssignmentDto.notDispatched: Boolean
    get() = status == "WAIT_APPROVAL" || endReason == "REJECT_HELPER" || endReason == "HELPER_INVALID"

/** 不以开工时间推断本人收单。返工可沿用原承接关系，领导也可核实后代记开工。 */
internal val RepairAssignmentDto.receiptLabel: String
    get() = when {
        status == "WAIT_APPROVAL" -> "待审批，尚未派出"
        endReason == "REJECT_HELPER" -> "审批驳回，未派出"
        endReason == "HELPER_INVALID" -> "人员变动，申请已失效"
        receiptStatus == "ACCEPTED" -> "已收到并承接"
        receiptStatus == "DECLINED" -> "已收到，无法承接"
        respondedAt == null && status == "PENDING" -> "未回应"
        else -> "本批次无本人回执"
    }

/** 未回应仅展示派出起点，没有本人回执的批次不补造响应时间。 */
internal val RepairAssignmentDto.receiptSummary: String
    get() = when {
        notDispatched -> receiptLabel
        respondedAt != null -> "$receiptLabel · ${TimeUtil.display(respondedAt)}"
        status == "PENDING" && assignedAt != null -> "$receiptLabel · ${TimeUtil.display(assignedAt)} 派出"
        else -> receiptLabel
    }

/** 先承接再拒接时，首次响应仍有效，拒接时间取同一批次的异常记录。 */
internal fun RepairOrderDetailDto.laterDecline(item: RepairAssignmentDto): String? =
    if (item.receiptStatus == "ACCEPTED") {
        exceptions.firstOrNull { it.assignmentId == item.id && it.exceptionType == "DECLINE" }?.reportedAt
    } else null

/** 领导可能在已有开工记录后恢复处理，仅标出对应批次的代办流水。 */
internal fun RepairOrderDetailDto.proxyEvents(item: RepairAssignmentDto): List<AuditDto> =
    events.filter { it.targetRecord == item.id.toString() && (it.action == "PROXY_START" || it.action == "RESUME") }

@Composable
internal fun ExecutionShift(item: RepairAssignmentDto) {
    val shift = item.shift
    val title = if (item.notDispatched) "拟派班次" else "执行班次"
    if (shift == null) {
        LabeledValue(title, if (item.scheduleId == null) "未关联排班" else "班次信息不可用")
        return
    }
    LabeledValue(title, shiftTypeLabel(shift.shiftType) + if (shift.substituted) " · 替班" else "")
    LabeledValue("上班时间", TimeUtil.display(shift.startAt))
    LabeledValue("下班时间", TimeUtil.display(shift.endAt))
}

internal val RepairExceptionDto.typeLabel: String
    get() = when (exceptionType) {
        "DECLINE" -> "已收到，无法承接"
        "ASSIST" -> "申请协助"
        "HANDOVER" -> "发起交接"
        "HELPER_APPROVAL" -> "跨车间协作审批"
        "HELPER_INVALID" -> "人员变动，协作申请失效"
        "TIMEOUT" -> "超时待介入"
        else -> exceptionType
    }

/** 查找当前工单内的人名，未保存快照时保留账号编号，避免错认其他人。 */
internal fun RepairOrderDetailDto.nameOf(id: Long?): String? {
    if (id == null) return null
    return currentHandlerName?.takeIf { id == order?.currentHandlerId }
        ?: assignments.lastOrNull { it.employeeId == id }?.employeeName
        ?: events.lastOrNull { it.operatorId == id }?.operatorSnapshot.snapshotDisplayName()
        ?: "账号 $id"
}

/** 领导重点关注的在办事项优先展示。已处置事项仍保留报告与核实时间。 */
@Composable
internal fun RepairHistory(detail: RepairOrderDetailDto) {
    if (detail.exceptions.isNotEmpty()) {
        SectionCard(title = "异常与处理记录") {
            detail.exceptions.asReversed().sortedByDescending { it.status == "OPEN" }.forEachIndexed { index, item ->
                if (index > 0) SectionDivider()
                val open = item.status == "OPEN"
                val employee = detail.assignments.firstOrNull { it.id == item.assignmentId }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        listOfNotNull(item.typeLabel, employee?.let { "第 ${it.assignmentNo ?: "-"} 批 ${it.displayLabel}" }).joinToString(" · "),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    StatusChip(
                        text = if (open) "待处理" else if (item.status == "CANCELLED") "已取消" else "已处理",
                        tone = if (open) Tone.WARNING else Tone.NEUTRAL
                    )
                }
                LabeledValue(if (item.exceptionType == "DECLINE") "拒接时间" else "报告时间", TimeUtil.display(item.reportedAt))
                LabeledValue("发起人", detail.nameOf(item.reportedBy) ?: "系统")
                if (open) {
                    LabeledValue("待处理人", detail.nameOf(item.handlerId) ?: "待分配")
                } else {
                    LabeledValue("处理人", detail.nameOf(item.resolvedBy))
                    LabeledValue("处理时间", TimeUtil.display(item.resolvedAt))
                    LabeledValue("处理方式", Labels.auditAction(item.resolutionType, "REPAIR"))
                }
                if (!item.verifiedReason.isNullOrBlank()) LabeledValue("核实原因", item.verifiedReason)
                if (!item.resolutionNote.isNullOrBlank() && item.resolutionNote != item.verifiedReason) {
                    LabeledValue("处理说明", item.resolutionNote)
                }
            }
        }
    }
    if (detail.assignments.isNotEmpty()) {
        SectionCard(title = "派工班次与个人回执") {
            detail.assignments.sortedByDescending { it.assignmentNo }.forEachIndexed { index, item ->
                if (index > 0) SectionDivider()
                val role = if (item.participantRole == "MAIN") "主修" else "协作"
                val stage = when (item.status) {
                    "WAIT_APPROVAL" -> "待审批"
                    "PENDING" -> "待回应"
                    "ACTIVE" -> "已参与"
                    "ENDED" -> "已结束"
                    else -> item.status
                }
                Text(
                    "第 ${item.roundNo ?: "-"} 轮 / 第 ${item.assignmentNo ?: "-"} 批 · $role ${item.displayLabel} · $stage",
                    style = MaterialTheme.typography.titleSmall
                )
                ExecutionShift(item)
                LabeledValue(if (item.notDispatched) "申请人" else "派工人", detail.nameOf(item.assignedBy))
                if (item.assignedAt != null) {
                    LabeledValue(if (item.notDispatched) "申请时间" else "派工时间", TimeUtil.display(item.assignedAt))
                }
                LabeledValue("员工回执", item.receiptLabel)
                if (item.respondedAt != null) {
                    val title = when (item.receiptStatus) {
                        "ACCEPTED" -> "承接时间"
                        "DECLINED" -> "拒接时间"
                        else -> "回应时间"
                    }
                    LabeledValue(title, TimeUtil.display(item.respondedAt))
                }
                detail.laterDecline(item)?.let { LabeledValue("后续拒接", TimeUtil.display(it)) }
                detail.proxyEvents(item).forEach { event ->
                    val actor = event.operatorSnapshot.snapshotDisplayName() ?: detail.nameOf(event.operatorId)
                    LabeledValue(if (event.action == "RESUME") "代办恢复" else "代记开工",
                        listOfNotNull(actor, TimeUtil.display(event.occurredAt)).joinToString(" · "))
                }
                if (item.startedAt != null) LabeledValue("开工时间", TimeUtil.display(item.startedAt))
                if (item.endedAt != null) {
                    LabeledValue("结束时间", TimeUtil.display(item.endedAt))
                    LabeledValue("结束原因", Labels.auditAction(item.endReason, "REPAIR"))
                }
            }
        }
    }
}
