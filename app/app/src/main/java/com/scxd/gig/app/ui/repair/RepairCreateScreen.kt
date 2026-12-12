package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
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

/**
 * 报修派工。
 *
 * 设备报修只选机台；检具报修还要确认工位——服务端把工位写进 machineCode，
 * 到岗照的水印内容就取自它，台账没有工位时必须手填，否则服务端会拒绝。
 */
@Composable
fun RepairCreateScreen(
    viewModel: RepairCreateViewModel,
    onBack: () -> Unit,
    onCreated: (String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    var showMachines by remember { mutableStateOf(false) }
    var showFixtures by remember { mutableStateOf(false) }
    var showCandidates by remember { mutableStateOf(false) }

    val selectedMachine = state.machines.firstOrNull { it.id == state.machineId }
    val selectedFixture = state.fixtures.firstOrNull { it.id == state.fixtureAssetId }
    val selectedCandidate = state.candidates.firstOrNull { it.id == state.assigneeId }

    // 故障分类可留空：未分类也是合法报修，不强迫现场先选分类。
    val faultTypeOptions: List<Pair<String?, String>> = listOf<Pair<String?, String>>(null to "未分类") +
        state.faultTypes.mapNotNull { type -> type.code?.let { it to type.displayLabel } }

    Scaffold(
        topBar = { GigTopBar(title = "报修派工", onBack = onBack) },
        bottomBar = {
            ActionBar {
                val created = state.createdRepairNo
                if (created != null) {
                    OutlinedButton(
                        onClick = viewModel::reset,
                        modifier = Modifier.weight(1f)
                    ) { Text("再报修一张") }
                    Button(
                        onClick = { onCreated(created) },
                        modifier = Modifier.weight(1f)
                    ) { Text("查看单据") }
                } else {
                    Button(
                        onClick = viewModel::submit,
                        enabled = state.canSubmit,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (state.submitting) "提交中…" else "报修并派工") }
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
                state.loading && state.machines.isEmpty() && state.fixtures.isEmpty() -> LoadingBlock()
                state.error != null && state.machines.isEmpty() && state.fixtures.isEmpty() ->
                    ErrorBlock(message = state.error!!, onRetry = viewModel::retryLoad)

                else -> {
                    NoticeBanner(
                        text = "提交后单据处于待接单状态，维修员接单后才开始计时。",
                        tone = Tone.INFO
                    )

                    SectionCard(title = "报修对象") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                RepairCreateViewModel.OBJECT_EQUIPMENT to "设备",
                                RepairCreateViewModel.OBJECT_FIXTURE to "检具"
                            ).forEach { option ->
                                FilterChip(
                                    selected = state.objectType == option.first,
                                    onClick = { viewModel.onObjectTypeChange(option.first) },
                                    label = { Text(option.second) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))

                        if (state.isFixture) {
                            PickerField(
                                label = "检具",
                                value = selectedFixture?.displayLabel,
                                required = true,
                                onClick = { showFixtures = true }
                            )
                            Spacer(Modifier.height(8.dp))
                            FormTextField(
                                value = state.objectName,
                                onValueChange = viewModel::onObjectNameChange,
                                label = "检具名称",
                                placeholder = "默认取台账名称",
                                maxLength = 100
                            )
                            Spacer(Modifier.height(8.dp))
                            FormTextField(
                                value = state.objectCode,
                                onValueChange = viewModel::onObjectCodeChange,
                                label = "检具编号",
                                placeholder = "默认取台账编号",
                                maxLength = 100
                            )
                            Spacer(Modifier.height(8.dp))
                            FormTextField(
                                value = state.station,
                                onValueChange = viewModel::onStationChange,
                                label = "所在工位",
                                required = true,
                                maxLength = 100,
                                isError = state.station.isBlank(),
                                supportingText = "工位是到岗照的水印内容，不能为空"
                            )
                        } else {
                            PickerField(
                                label = "机台",
                                value = selectedMachine?.displayLabel,
                                required = true,
                                onClick = { showMachines = true }
                            )
                            Spacer(Modifier.height(8.dp))
                            FormTextField(
                                value = state.station,
                                onValueChange = viewModel::onStationChange,
                                label = "所在工位",
                                placeholder = "选填",
                                maxLength = 100
                            )
                        }
                    }

                    SectionCard(title = "故障情况") {
                        FormTextField(
                            value = state.faultDescription,
                            onValueChange = viewModel::onFaultDescriptionChange,
                            label = "故障说明",
                            required = true,
                            singleLine = false,
                            minLines = 3,
                            maxLength = 1000
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "故障分类",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(faultTypeOptions) { option ->
                                FilterChip(
                                    selected = state.faultType == option.first,
                                    onClick = { viewModel.onFaultTypeChange(option.first) },
                                    label = { Text(option.second) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "紧急程度",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("NORMAL" to "一般", "URGENT" to "紧急").forEach { option ->
                                FilterChip(
                                    selected = state.urgency == option.first,
                                    onClick = { viewModel.onUrgencyChange(option.first) },
                                    label = { Text(option.second) }
                                )
                            }
                        }
                    }

                    SectionCard(title = "派工") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("RANDOM" to "随机派工", "DESIGNATED" to "指定人员").forEach { option ->
                                FilterChip(
                                    selected = state.assignType == option.first,
                                    onClick = { viewModel.onAssignTypeChange(option.first) },
                                    label = { Text(option.second) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (state.assignType == "DESIGNATED") {
                            PickerField(
                                label = "指定维修员",
                                value = selectedCandidate?.displayLabel,
                                required = true,
                                placeholder = if (state.candidates.isEmpty()) "点击加载本车间维修员" else "请选择",
                                onClick = {
                                    viewModel.loadCandidates()
                                    showCandidates = true
                                }
                            )
                            val workshopId = viewModel.scheduleWorkshopId
                            if (workshopId != null && selectedCandidate?.id != null) {
                                RepairShiftField(
                                    workshopId = workshopId,
                                    employeeId = selectedCandidate.id,
                                    selected = state.schedule,
                                    load = viewModel::shifts,
                                    onSelect = viewModel::onScheduleChange
                                )
                            }
                        } else {
                            Text(
                                text = "由服务端在本车间启用中的维修员里抽取，不需要选择人员。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FormTextField(
                            label = "关联维修单号（故障复发时填写）",
                            value = state.relatedRepairNo,
                            onValueChange = viewModel::onRelatedRepairChange,
                            maxLength = 32
                        )
                        DateTimeField(
                            label = "期望修复时间",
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

    if (showFixtures) {
        ChoiceDialog(
            title = "选择检具",
            options = state.fixtures,
            selected = selectedFixture,
            label = { it.displayLabel },
            emptyText = "本车间没有启用中的检具",
            onSelect = {
                viewModel.onFixtureChange(it.id)
                showFixtures = false
            },
            onDismiss = { showFixtures = false }
        )
    }

    if (showCandidates) {
        ChoiceDialog(
            title = "选择维修员",
            options = state.candidates,
            selected = selectedCandidate,
            label = { it.displayLabel },
            emptyText = "本车间没有可派的维修员，请改用随机派工",
            onSelect = {
                viewModel.onAssigneeChange(it.id)
                showCandidates = false
            },
            onDismiss = { showCandidates = false }
        )
    }
}
