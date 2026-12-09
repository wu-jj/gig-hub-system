package com.scxd.gig.app.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.ui.common.ActionBar
import com.scxd.gig.app.ui.common.ChoiceDialog
import com.scxd.gig.app.ui.common.DateTimeField
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.MultiChoiceDialog
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.PickerField
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.Tone

/**
 * 保存待准备。
 *
 * 表单只判断"能不能提交"，字段是否被接受仍由服务端校验；
 * 基础资料只给本车间启用项，停用资料不进入候选。
 */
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
    var showItems by remember { mutableStateOf(false) }

    val selectedMachine = state.machines.firstOrNull { it.id == state.machineId }
    val selectedProduct = state.products.firstOrNull { it.id == state.productId }
    val selectedProcess = state.availableProcesses.firstOrNull { it.id == state.processId }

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
                    ) { Text(if (state.submitting) "保存中…" else "保存为待准备") }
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
                    NoticeBanner(
                        text = "保存后单据处于待准备状态，确认准备完成后再派发给调试员。",
                        tone = Tone.INFO
                    )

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
                            required = true,
                            onClick = { showProcesses = true }
                        )
                    }

                    SectionCard(title = "准备情况") {
                        PickerField(
                            label = "准备缺项",
                            value = state.preparationItems
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString("、"),
                            placeholder = "请选择至少一项",
                            required = true,
                            onClick = { showItems = true }
                        )
                        Spacer(Modifier.height(8.dp))
                        FormTextField(
                            value = state.preparationDescription,
                            onValueChange = viewModel::onPreparationDescriptionChange,
                            label = "准备情况说明",
                            required = true,
                            singleLine = false,
                            minLines = 3,
                            maxLength = 1000
                        )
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

    if (showItems) {
        MultiChoiceDialog(
            title = "准备缺项",
            options = Labels.PREPARATION_ITEMS,
            initial = state.preparationItems,
            label = { it },
            onConfirm = { items ->
                viewModel.onPreparationItemsChange(items.toSet())
                showItems = false
            },
            onDismiss = { showItems = false }
        )
    }
}
