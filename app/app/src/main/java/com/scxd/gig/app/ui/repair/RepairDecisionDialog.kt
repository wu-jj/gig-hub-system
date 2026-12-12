package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.RepairExceptionDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairShiftDto
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.common.ChoiceDialog
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.PickerField

/**
 * 主任及上级核实后的办理窗口。现场人员的收单、协助和交接不进入此表单。
 * 人员按工单权限加载；跨车间协作仅提交邀请，等待对方车间批准。
 */
@Composable
internal fun RepairDecisionDialog(
    action: RepairAction,
    detail: RepairOrderDetailDto,
    user: UserVo?,
    viewModel: RepairDetailViewModel,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var relatedNo by remember { mutableStateOf("") }
    var crossWorkshop by remember { mutableStateOf(false) }
    var candidate by remember(crossWorkshop) { mutableStateOf<UserAccountDto?>(null) }
    var schedule by remember(candidate) { mutableStateOf<RepairShiftDto?>(null) }
    val issues = detail.issuesFor(action)
    val issueLabel = if (action == RepairAction.RESOLVE_HELPER) "协作异常" else "协作申请"
    var approval by remember(issues) { mutableStateOf(issues.singleOrNull()) }
    var helper by remember(detail.helpers) { mutableStateOf(detail.helpers.singleOrNull()) }
    var picking by remember { mutableStateOf(false) }
    val canSubmit = reason.isNotBlank() && when {
        action.requiresCandidate -> candidate?.id != null
        action.requiresIssue -> approval != null
        action == RepairAction.END_HELPER -> helper != null
        else -> true
    }
    val targetId = when {
        action.requiresCandidate -> candidate?.id
        action == RepairAction.END_HELPER -> helper?.employeeId
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(action.label) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val hint = when (action) {
                    RepairAction.PROXY_START -> "请先核实员工正在维修。系统记录代办人和时间，保留员工本人的原始回执。"
                    RepairAction.REASSIGN -> "可更换主修人，或给原维修员另选班次。原派工将结束，新派工需重新确认。"
                    RepairAction.RESUME -> "确认人员、物料和现场条件已满足后，再恢复处理中。"
                    RepairAction.CORRECT -> "仅用于误验收。保留原结论并增加纠错轮次，故障复发请另开维修单。"
                    RepairAction.TAKE_OVER -> "接管后由你负责处理当前事项，保留原责任人和超时记录。"
                    RepairAction.VOID -> "作废前请核实未处置的采购。若为重复报修，请关联保留的维修单。"
                    else -> null
                }
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium)
                if (action == RepairAction.ADD_HELPER) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!crossWorkshop, { crossWorkshop = false }, { Text("本车间") })
                        FilterChip(crossWorkshop, { crossWorkshop = true }, { Text("跨车间") })
                    }
                    if (crossWorkshop) Text("对方车间批准后生效，班次自动匹配。")
                }
                if (action.requiresCandidate) {
                    CandidateField(
                        viewModel = viewModel,
                        crossWorkshop = crossWorkshop,
                        detail = detail,
                        action = action,
                        selected = candidate,
                        onSelect = { candidate = it }
                    )
                    val workshopId = detail.order?.workshopId
                    val employeeId = candidate?.id
                    if (!crossWorkshop && workshopId != null && employeeId != null &&
                        user?.hasPermission(Perm.WORKFLOW_SCHEDULE_QUERY) == true
                    ) {
                        RepairShiftField(
                            workshopId, employeeId, schedule, viewModel::shifts, onSelect = { schedule = it }
                        )
                    }
                }
                if (action.requiresIssue) {
                    fun caption(issue: RepairExceptionDto): String {
                        val employee = detail.assignments.find { it.id == issue.assignmentId }
                        return "${employee?.displayLabel ?: "协作人员"} · ${issue.typeLabel} · ${TimeUtil.display(issue.reportedAt)}"
                    }
                    PickerField(
                        label = "待处理的$issueLabel",
                        value = approval?.let { caption(it) },
                        required = true,
                        onClick = { picking = true }
                    )
                    if (picking) {
                        ChoiceDialog(
                            title = "选择$issueLabel",
                            options = issues,
                            selected = approval,
                            label = { caption(it) },
                            onSelect = { approval = it; picking = false },
                            onDismiss = { picking = false }
                        )
                    }
                }
                if (action == RepairAction.END_HELPER) {
                    PickerField("结束协作的人员", helper?.displayLabel, { picking = true }, required = true)
                    if (picking) {
                        ChoiceDialog(
                            title = "选择协作人员",
                            options = detail.helpers,
                            selected = helper,
                            label = { it.displayLabel },
                            onSelect = { helper = it; picking = false },
                            onDismiss = { picking = false }
                        )
                    }
                }
                if (action == RepairAction.VOID) {
                    FormTextField(relatedNo, { relatedNo = it }, "关联维修单号（选填）", maxLength = 32)
                }
                FormTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = if (action == RepairAction.VOID) "作废原因" else "核实情况及处理说明",
                    required = true,
                    singleLine = false,
                    minLines = 2,
                    maxLength = 1000
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSubmit,
                onClick = {
                    if (action == RepairAction.VOID) {
                        viewModel.voidOrder(reason.trim(), relatedNo.trim().ifEmpty { null })
                    } else {
                        viewModel.workflow(
                            action, reason.trim(), targetId, schedule?.id,
                            exceptionNo = approval?.exceptionNo.takeIf { action.requiresIssue }
                        )
                    }
                    onDismiss()
                }
            ) { Text(if (action == RepairAction.VOID) "确认作废" else "确认提交") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 选择范围切换时清除旧数据，未结束的协作和待审批邀请不能重复添加。 */
@Composable
private fun CandidateField(
    viewModel: RepairDetailViewModel,
    crossWorkshop: Boolean,
    detail: RepairOrderDetailDto,
    action: RepairAction,
    selected: UserAccountDto?,
    onSelect: (UserAccountDto) -> Unit
) {
    var picking by remember { mutableStateOf(false) }
    var candidates by remember(crossWorkshop) { mutableStateOf<List<UserAccountDto>?>(null) }
    var error by remember(crossWorkshop) { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(crossWorkshop, retry) {
        error = null
        viewModel.candidates(crossWorkshop).onSuccess { people ->
            val busy = detail.assignments.filter { it.status in setOf("PENDING", "ACTIVE", "WAIT_APPROVAL") }
            candidates = people.filter { person ->
                person.id != null && person.enabled != false &&
                    (person.workshopId != detail.order?.workshopId) == crossWorkshop &&
                    (action != RepairAction.ADD_HELPER || busy.none { it.employeeId == person.id })
            }
        }.onFailure { error = it.message ?: "加载人员失败" }
    }
    fun label(person: UserAccountDto) = listOfNotNull(
        person.displayLabel, person.employeeNo, person.workshopId?.let { "车间 $it" }.takeIf { crossWorkshop }
    ).distinct().joinToString(" · ")
    PickerField(
        label = if (action == RepairAction.ADD_HELPER) "协作人员" else "主修人",
        value = selected?.let(::label),
        required = true,
        enabled = candidates != null,
        placeholder = when {
            error != null -> error.orEmpty()
            candidates == null -> "正在加载维修员…"
            candidates.isNullOrEmpty() -> "暂无可派人员"
            else -> "请选择维修员"
        },
        onClick = { picking = true }
    )
    if (error != null) TextButton(onClick = { retry++ }) { Text("重新加载人员") }
    if (picking) {
        ChoiceDialog(
            title = "选择维修员",
            options = candidates.orEmpty(),
            selected = selected,
            label = ::label,
            onSelect = { onSelect(it); picking = false },
            onDismiss = { picking = false }
        )
    }
}
