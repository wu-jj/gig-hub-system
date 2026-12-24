package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.common.ActionBar
import com.scxd.gig.app.ui.common.ButtonGrid
import com.scxd.gig.app.ui.common.LabeledValue
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.debug.OrderFacts
import com.scxd.gig.app.ui.debug.OrderProgress
import com.scxd.gig.app.ui.debug.OrderTitle
import com.scxd.gig.app.ui.debug.rememberOrderLocation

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
    onHandover: () -> Unit
) {
    val order = detail.order ?: return
    val current = detail.currentMain
    val focus = detail.focusAssignment(user?.userId)
    val helpers = detail.helpers.filter { it.status == "ACTIVE" }
    val location = rememberOrderLocation()
    var decision by remember(order.businessVersion) { mutableStateOf<RepairAction?>(null) }

    fun perform(action: RepairAction) {
        when {
            action == RepairAction.HANDOVER -> onHandover()
            actions.isDirect(action) -> viewModel.workflow(action)
            else -> decision = action
        }
    }

    SectionCard {
        val fixture = order.objectType == "FIXTURE"
        val number = if (fixture) order.objectCode else order.machineCode
        OrderTitle(order.repairNo, number ?: order.objectName ?: "维修单",
            listOfNotNull(order.faultType, Labels.repairObjectType(order.objectType), order.objectName ?: order.machineName)
                .joinToString(" · "),
            Labels.repairStatus(order.status), StatusTone.of(order.status))
        OrderProgress(listOf("报修", "接单", "到岗", "完工", "确认", "成功"), detail.repairStep())
        if (order.urgency == "URGENT") StatusChip("紧急", Tone.DANGER)
        LabeledValue("故障说明", order.faultDescription)
        OrderFacts(
            "工厂" to location.factoryLabel(order.factoryId), "车间" to location.workshopLabel(order.workshopId),
            "主修人" to (current?.displayLabel ?: order.assigneeSnapshot.snapshotDisplayName() ?: "待改派"),
            "期望修复" to TimeUtil.display(order.expectedAt),
            "报修人" to order.dispatchedSnapshot.snapshotDisplayName(), "报修派工" to TimeUtil.display(order.dispatchedAt)
        )
        if (order.status == "REWORKING") {
            detail.rounds.filter { it.confirmResult == "REWORK" }.maxByOrNull { it.roundNo ?: 0 }
                ?.confirmReason?.let { NoticeBanner("返工原因 · $it", Tone.WARNING) }
        }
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
            val others = actions.actions.filterNot { it == actions.primary || it == RepairAction.DECLINE }
            if (others.isNotEmpty()) {
                ButtonGrid(others.map { action -> action.label to { perform(action) } }, enabled)
            }
        }
    }

    val selected = decision
    if (selected != null) {
        RepairDecisionDialog(selected, detail, user, viewModel, onDismiss = { decision = null })
    }
}

/** 常用现场操作始终可达。确认成功直接提交，退回需单独填写原因。 */
@Composable
internal fun RepairActionDock(
    detail: RepairOrderDetailDto,
    actions: RepairActions,
    enabled: Boolean,
    viewModel: RepairDetailViewModel,
    successNote: String,
    onHandover: () -> Unit,
    onArrival: () -> Unit,
    onCompletion: () -> Unit,
    onResume: () -> Unit,
    onApplyPurchase: (String, Int) -> Unit,
    onBack: () -> Unit
) {
    val order = detail.order ?: return
    val primary = actions.primary
    var rework by remember(order.businessVersion) { mutableStateOf(false) }
    ActionBar {
        if (actions.showHandover(order.status)) {
            OutlinedButton(onClick = onHandover, enabled = enabled, modifier = Modifier.weight(1.2f)) {
                Text("申请交接")
            }
        } else if (RepairAction.DECLINE in actions.actions) {
            OutlinedButton(onClick = { viewModel.workflow(RepairAction.DECLINE) },
                enabled = enabled, modifier = Modifier.weight(1.2f)) { Text(RepairAction.DECLINE.label) }
        }
        if (primary == null && actions.applyPurchase && order.repairNo != null && order.currentRoundNo != null) {
            OutlinedButton(onClick = { onApplyPurchase(order.repairNo, order.currentRoundNo) },
                enabled = enabled, modifier = Modifier.weight(1f)) { Text("申请采购") }
        }
        if (primary == RepairAction.CONFIRM) {
            OutlinedButton(onClick = { rework = true }, enabled = enabled, modifier = Modifier.weight(1f)) {
                Text("退回返工")
            }
        }
        val label = when {
            primary == RepairAction.CONFIRM -> "确认维修成功"
            primary != null -> primary.label
            actions.resumePurchase -> "待料恢复维修"
            actions.missingPhotoAssignment -> "刷新派工"
            actions.arrivalPhoto -> "拍到岗照"
            actions.completionPhoto -> "拍完工照"
            else -> "返回列表"
        }
        Button(onClick = {
            when {
                primary == RepairAction.CONFIRM -> viewModel.confirm("SUCCESS", successNote.trim())
                primary == RepairAction.ACCEPT -> viewModel.accept()
                primary == RepairAction.REQUEST_CONFIRM -> viewModel.requestConfirm(null)
                primary != null -> viewModel.workflow(primary)
                actions.resumePurchase -> onResume()
                actions.missingPhotoAssignment -> viewModel.refresh()
                actions.arrivalPhoto -> onArrival()
                actions.completionPhoto -> onCompletion()
                else -> onBack()
            }
        }, enabled = enabled, modifier = Modifier.weight(1f)) { Text(label) }
    }
    if (rework && primary == RepairAction.CONFIRM && enabled) {
        RepairReworkDialog(
            onConfirm = { reason ->
                rework = false
                viewModel.confirm("REWORK", reason)
            },
            onDismiss = { rework = false }
        )
    }
}
