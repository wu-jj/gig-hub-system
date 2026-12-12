package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.common.ButtonGrid
import com.scxd.gig.app.ui.common.LabeledValue
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.Tone

/**
 * 当前动作紧随设备和故障，维修员无需翻过工时、历史照片和流水。
 * 升级时展示真实待办责任人，不能把提醒上级当成员工的回执。
 */
@Composable
internal fun RepairActionPanel(
    detail: RepairOrderDetailDto,
    actions: RepairActions,
    user: UserVo?,
    enabled: Boolean,
    viewModel: RepairDetailViewModel,
    onArrival: () -> Unit,
    onCompletion: () -> Unit
) {
    val order = detail.order ?: return
    val current = detail.currentMain
    val focus = detail.focusAssignment(user?.userId)
    val helpers = detail.helpers.filter { it.status == "ACTIVE" }
    val missing = missingRepairPhotos(detail.attachments, order.currentRoundNo)
    var decision by remember(order.businessVersion) { mutableStateOf<RepairAction?>(null) }

    fun perform(action: RepairAction) {
        when {
            action == RepairAction.ACCEPT -> viewModel.accept()
            action == RepairAction.REQUEST_CONFIRM -> viewModel.requestConfirm(null)
            actions.isDirect(action) -> viewModel.workflow(action)
            else -> decision = action
        }
    }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = order.repairNo.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            if (order.urgency == "URGENT") StatusChip("紧急", Tone.DANGER)
            StatusChip(Labels.repairStatus(order.status), StatusTone.of(order.status))
        }
        LabeledValue("报修对象", listOfNotNull(order.objectName ?: order.machineName, order.machineCode)
            .distinct().joinToString(" · "))
        LabeledValue("故障说明", order.faultDescription)
        LabeledValue("主修人", current?.displayLabel ?: order.assigneeSnapshot.snapshotDisplayName() ?: "待改派")
        if (focus != null) {
            if (focus.participantRole == "HELPER") LabeledValue("我的协作", focus.displayLabel)
            LabeledValue(focus.receiptTitle(user?.userId), focus.receiptSummary)
            detail.laterDecline(focus)?.let { LabeledValue("后续拒接", TimeUtil.display(it)) }
            ExecutionShift(focus)
        }
        if (helpers.isNotEmpty()) LabeledValue("协作中", helpers.joinToString("、") { it.displayLabel })
        if (order.statusChangedAt != null) LabeledValue("状态更新时间", TimeUtil.display(order.statusChangedAt))
        if (order.currentHandlerId != null) LabeledValue("待处理人", detail.nameOf(order.currentHandlerId))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val pending = detail.exceptions.filter { it.status == "OPEN" }
                .map { it.typeLabel }.distinct().joinToString("、")
            if (pending.isNotEmpty() || (order.escalationLevel ?: 0) > 0) {
                val escalation = order.escalationLevel?.takeIf { it > 0 }?.let { "已上报 $it 级" }
                NoticeBanner(listOfNotNull(escalation, pending.ifBlank { null }).joinToString(" · "), Tone.WARNING)
            }
            val primary = actions.actions.firstOrNull {
                it in setOf(RepairAction.ACCEPT, RepairAction.ACCEPT_HELPER, RepairAction.START,
                    RepairAction.REQUEST_CONFIRM, RepairAction.CONFIRM)
            }
            if (primary != null) {
                Button(
                    onClick = { perform(primary) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (primary == RepairAction.START && order.status == "REWORKING") "开始返工" else primary.label)
                }
            } else if (actions.arrivalPhoto && "到岗照" in missing) {
                Button(onClick = onArrival, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("拍到岗照") }
            } else if (actions.completionPhoto && "完工照" in missing) {
                Button(onClick = onCompletion, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("拍完工照") }
            }
            if (RepairAction.DECLINE in actions.actions) {
                OutlinedButton(
                    onClick = { perform(RepairAction.DECLINE) }, enabled = enabled, modifier = Modifier.fillMaxWidth()
                ) { Text(RepairAction.DECLINE.label) }
            }
            val others = actions.actions.filterNot { it == primary || it == RepairAction.DECLINE }
            if (others.isNotEmpty()) {
                ButtonGrid(others.map { action -> action.label to { perform(action) } }, enabled)
            }
        }
    }

    val selected = decision
    if (selected == RepairAction.CONFIRM) {
        RepairConfirmDialog(
            onConfirm = { result, reason ->
                decision = null
                viewModel.confirm(result, reason)
            },
            onDismiss = { decision = null }
        )
    } else if (selected != null) {
        RepairDecisionDialog(selected, detail, user, viewModel, onDismiss = { decision = null })
    }
}
