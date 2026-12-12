package com.scxd.gig.app.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
                    Button(
                        onClick = viewModel::submit,
                        enabled = state.canSubmit,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                state.submitting -> "提交中…"
                                state.allReady -> "确认准备并派发"
                                else -> "保存待准备"
                            }
                        )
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
                state.loading && state.machines.isEmpty() && state.products.isEmpty() -> LoadingBlock()
                state.error != null && state.machines.isEmpty() && state.products.isEmpty() ->
                    ErrorBlock(message = state.error!!, onRetry = viewModel::retryLoad)

                else -> {
                    SectionCard(title = "机台与产品") {
                        PickerField(
                            label = "机台",
                            value = selectedMachine?.displayLabel,
                            required = true,
                            onClick = { showMachines = true }
                        )
                        Spacer(Modifier.height(8.dp))
                        PickerField(
                            label = "产品",
                            value = selectedProduct?.displayLabel,
                            required = true,
                            onClick = { showProducts = true }
                        )
                        Spacer(Modifier.height(8.dp))
                        PickerField(
                            label = "工序",
                            value = selectedProcess?.displayLabel,
                            placeholder = when {
                                state.productId == null -> "请先选择产品"
                                state.availableProcesses.isEmpty() -> "该产品没有可用工序"
                                else -> "请选择"
                            },
                            required = true,
                            enabled = state.productId != null && state.availableProcesses.isNotEmpty(),
                            onClick = { showProcesses = true }
                        )
                    }

                    SectionCard(title = "准备情况") {
                        DebugPreparationItem.entries.forEach { item ->
                            PreparationCheckbox(
                                item = item,
                                checked = item in state.readyItems,
                                enabled = !state.submitting && state.createdOrderNo == null,
                                onCheckedChange = { viewModel.onPreparationChange(item, it) }
                            )
                        }
                        if (!state.allReady) {
                            Spacer(Modifier.height(8.dp))
                            FormTextField(
                                value = state.preparationDescription,
                                onValueChange = viewModel::onPreparationDescriptionChange,
                                label = "缺项说明",
                                required = true,
                                singleLine = false,
                                minLines = 2,
                                maxLength = 1000,
                                enabled = !state.submitting && state.createdOrderNo == null
                            )
                        }
                    }

                    if (state.allReady && state.canDispatch) {
                        SectionCard(title = "派单方式") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DebugDispatchMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = state.dispatchMode == mode,
                                        onClick = { viewModel.onDispatchModeChange(mode) },
                                        enabled = !state.submitting && state.createdOrderNo == null &&
                                            (mode == DebugDispatchMode.RANDOM || state.canQueryCandidates),
                                        label = { Text(mode.label) }
                                    )
                                }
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
                    } else if (state.allReady) {
                        NoticeBanner("当前账号无调试派发权限", Tone.WARNING)
                    }

                    SectionCard(title = "补充信息") {
                        FormTextField(
                            value = state.programDescription,
                            onValueChange = viewModel::onProgramDescriptionChange,
                            label = "程序说明",
                            singleLine = false,
                            minLines = 2,
                            maxLength = 1000
                        )
                        Spacer(Modifier.height(8.dp))
                        DateTimeField(
                            label = "要求完成时间",
                            value = state.expectedAt,
                            onValueChange = viewModel::onExpectedAtChange
                        )
                        Spacer(Modifier.height(8.dp))
                        FormTextField(
                            value = state.remark,
                            onValueChange = viewModel::onRemarkChange,
                            label = "备注",
                            singleLine = false,
                            minLines = 2,
                            maxLength = 1000
                        )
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

@Composable
private fun PreparationCheckbox(
    item: DebugPreparationItem,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(item.label, style = MaterialTheme.typography.bodyMedium)
    }
}
