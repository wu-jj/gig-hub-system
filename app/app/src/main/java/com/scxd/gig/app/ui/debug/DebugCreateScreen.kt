package com.scxd.gig.app.ui.debug

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.ui.common.ActionBar
import com.scxd.gig.app.ui.common.ChoiceDialog
import com.scxd.gig.app.ui.common.DateTimeField
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.PickerField
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.Tone

/** 新建时逐项记录准备结果。齐备时选择派单方式，存在缺项时填写说明。 */
@Composable
fun DebugCreateScreen(
    viewModel: DebugCreateViewModel,
    onBack: () -> Unit,
    onCreated: (String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    var showMachines by remember { mutableStateOf(false) }
    var showProducts by remember { mutableStateOf(false) }
    var showProcesses by remember { mutableStateOf(false) }
    var showAssignees by remember { mutableStateOf(false) }

    val selectedMachine = state.machines.firstOrNull { it.id == state.machineId }
    val selectedProduct = state.products.firstOrNull { it.id == state.productId }
    val selectedProcess = state.availableProcesses.firstOrNull { it.id == state.processId }
    val selectedAssignee = state.candidates.firstOrNull { it.id == state.assigneeId }

    val location = rememberOrderLocation()
    val editable = !state.submitting && state.createdOrderNo == null
    Scaffold(
        topBar = { GigTopBar(title = "新建调试单", onBack = onBack) },
        bottomBar = {
            ActionBar {
                val created = state.createdOrderNo
                if (created != null) {
                    OutlinedButton(
                        onClick = viewModel::reset,
                        modifier = Modifier.weight(1f)
                    ) { Text("再新建一张") }
                    Button(
                        onClick = { onCreated(created) },
                        modifier = Modifier.weight(1f)
                    ) { Text("查看单据") }
                } else {
                    OutlinedButton(
                        onClick = { viewModel.submit(dispatch = false) },
                        enabled = !state.requiredReady && state.canSubmit,
                        modifier = Modifier.weight(1f)
                    ) { Text(if (state.submitting && !state.requiredReady) "保存中…" else "保存待准备") }
                    Button(
                        onClick = { viewModel.submit(dispatch = true) },
                        enabled = state.requiredReady && state.canSubmit,
                        modifier = Modifier.weight(1.25f)
                    ) {
                        Text(if (state.submitting && state.requiredReady) "派发中…" else "确认准备并派发")
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.message != null) {
                NoticeBanner(text = state.message!!, tone = state.messageTone)
            }

            when {
                state.createdOrderNo != null -> SectionCard(title = "调试单已保存") {
                    OrderFacts("单号" to state.createdOrderNo, "机台" to selectedMachine?.displayLabel,
                        "调试产品" to selectedProduct?.displayLabel, "工序" to selectedProcess?.displayLabel)
                }
                state.loading && state.machines.isEmpty() && state.products.isEmpty() -> LoadingBlock()
                state.error != null && state.machines.isEmpty() && state.products.isEmpty() ->
                    ErrorBlock(message = state.error!!, onRetry = viewModel::retryLoad)

                else -> {
                    NoticeBanner("工厂和车间已自动带入。可指定本车间调试员，也可随机派单。", Tone.INFO)
                    SectionCard(title = "调试单信息") {
                        OrderFacts("工厂" to location.factoryLabel(location.factoryId),
                            "车间" to location.workshopLabel(location.workshopId))
                        Spacer(Modifier.height(10.dp))
                        PickerField(label = "机台号", value = selectedMachine?.displayLabel,
                            required = true, enabled = editable, onClick = { showMachines = true })
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PickerField(
                                label = "调试产品", value = selectedProduct?.displayLabel,
                                required = true, enabled = editable, onClick = { showProducts = true },
                                modifier = Modifier.weight(1f)
                            )
                            PickerField(
                                label = "工序", value = selectedProcess?.displayLabel,
                                placeholder = when {
                                    state.productId == null -> "请先选择产品"
                                    state.availableProcesses.isEmpty() -> "暂无可用工序"
                                    else -> "请选择"
                                },
                                required = true,
                                enabled = editable && state.productId != null && state.availableProcesses.isNotEmpty(),
                                onClick = { showProcesses = true }, modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FormTextField(
                            value = state.programDescription, onValueChange = viewModel::onProgramDescriptionChange,
                            label = "程序调试说明（选填）", placeholder = "描述本次需要调试的程序内容",
                            singleLine = false, minLines = 2, maxLength = 1000, enabled = editable
                        )
                    }

                    SectionCard(title = "准备工作", trailing = {
                        StatusChip(state.readyItems.confirmationProgress(),
                            if (state.requiredReady) Tone.SUCCESS else Tone.WARNING)
                    }) {
                        Text("前四项必选，其他物品选填。缺少必选项时，请填写说明并保存待准备。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PreparationChecks(state.readyItems, editable, viewModel::onPreparationChange)
                        Spacer(Modifier.height(8.dp))
                        FormTextField(
                            value = state.preparationDescription,
                            onValueChange = viewModel::onPreparationDescriptionChange,
                            label = if (state.requiredReady) "准备说明（选填）" else "准备说明（缺项必填）",
                            required = !state.requiredReady,
                            singleLine = false,
                            minLines = 2,
                            maxLength = 1000,
                            enabled = editable
                        )
                    }

                    SectionCard(title = "完成时间与备注") {
                        DateTimeField(
                            label = "要求完成时间",
                            value = state.expectedAt,
                            onValueChange = viewModel::onExpectedAtChange
                        )
                        Spacer(Modifier.height(8.dp))
                        FormTextField(
                            value = state.remark,
                            onValueChange = viewModel::onRemarkChange, enabled = editable,
                            label = "备注",
                            singleLine = false,
                            minLines = 2,
                            maxLength = 1000
                        )
                    }
                    if (state.requiredReady && state.canDispatch) {
                        SectionCard(title = "派单方式") {
                            DebugDispatchMode.entries.forEach { mode ->
                                val random = mode == DebugDispatchMode.RANDOM
                                OrderOption(mode.label,
                                    if (random) "从本车间可用调试员中随机选择" else "从本车间选择一名调试员",
                                    state.dispatchMode == mode, editable && (random || state.canQueryCandidates)
                                ) { viewModel.onDispatchModeChange(mode) }
                                Spacer(Modifier.height(8.dp))
                            }
                            if (state.loadingCandidates) {
                                Text("正在读取本车间调试员", style = MaterialTheme.typography.bodySmall)
                            }
                            state.candidatesError?.let {
                                ErrorBlock(message = it, onRetry = viewModel::loadCandidates)
                            }
                            if (state.candidatesLoaded && state.candidates.isEmpty()) {
                                NoticeBanner("本车间暂无可派单的调试员", Tone.WARNING)
                            }
                            if (state.dispatchMode == DebugDispatchMode.DESIGNATED) {
                                PickerField(
                                    label = "调试员",
                                    value = selectedAssignee?.displayLabel,
                                    required = true,
                                    enabled = !state.submitting && state.createdOrderNo == null &&
                                        !state.loadingCandidates && state.candidates.isNotEmpty(),
                                    onClick = { showAssignees = true }
                                )
                            }
                        }
                    } else if (state.requiredReady) {
                        NoticeBanner("当前账号无调试派发权限", Tone.WARNING)
                    }

                }
            }
        }
    }

    if (showMachines) {
        ChoiceDialog(
            title = "选择机台",
            options = state.machines,
            selected = selectedMachine,
            label = { it.displayLabel },
            emptyText = "本车间没有启用中的机台",
            onSelect = {
                viewModel.onMachineChange(it.id)
                showMachines = false
            },
            onDismiss = { showMachines = false }
        )
    }

    if (showProducts) {
        ChoiceDialog(
            title = "选择产品",
            options = state.products,
            selected = selectedProduct,
            label = { it.displayLabel },
            emptyText = "没有启用中的产品",
            onSelect = {
                viewModel.onProductChange(it.id)
                showProducts = false
            },
            onDismiss = { showProducts = false }
        )
    }

    if (showProcesses) {
        ChoiceDialog(
            title = "选择工序",
            options = state.availableProcesses,
            selected = selectedProcess,
            label = { it.displayLabel },
            emptyText = "该产品没有可用工序",
            onSelect = {
                viewModel.onProcessChange(it.id)
                showProcesses = false
            },
            onDismiss = { showProcesses = false }
        )
    }

    if (showAssignees) {
        ChoiceDialog(
            title = "选择本车间调试员",
            options = state.candidates,
            selected = selectedAssignee,
            label = { it.displayLabel },
            onSelect = {
                viewModel.onAssigneeChange(it.id)
                showAssignees = false
            },
            onDismiss = { showAssignees = false }
        )
    }
}

/** 新建、现场反馈、首次派发和重派共用五个选项，选中代表的含义由所在表单说明。 */
@Composable
internal fun PreparationChecks(
    selected: Set<DebugPreparationItem>,
    enabled: Boolean,
    onChange: (DebugPreparationItem, Boolean) -> Unit
) {
    DebugPreparationItem.entries.chunked(2).forEach { items ->
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                PreparationCheckbox(item, item in selected, enabled, Modifier.weight(1f)) {
                    onChange(item, it)
                }
            }
            if (items.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun PreparationCheckbox(
    item: DebugPreparationItem,
    checked: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .border(1.dp, if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(8.dp))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            ).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(item.label, style = MaterialTheme.typography.bodyMedium)
    }
}
