package com.scxd.gig.app.ui.debug

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.data.model.DebugDefectRequest
import com.scxd.gig.app.data.model.DebugRoundDto
import com.scxd.gig.app.ui.common.FormTextField

/** 现场准备反馈：缺项至少选一项，情况说明必填。 */
@Composable
fun DebugFeedbackDialog(
    onConfirm: (List<String>, String) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf(setOf<String>()) }
    var description by remember { mutableStateOf("") }
    val canSubmit = selected.isNotEmpty() && description.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("现场准备反馈") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "缺项（至少选一项）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Labels.PREPARATION_ITEMS.forEach { item ->
                    val checked = item in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = if (checked) selected - item else selected + item
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(4.dp))
                        Text(item, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = "情况说明",
                    required = true,
                    singleLine = false,
                    minLines = 3,
                    maxLength = 1000
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        Labels.PREPARATION_ITEMS.filter { it in selected },
                        description.trim()
                    )
                },
                enabled = canSubmit
            ) { Text("提交") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private data class DefectDraft(
    val dimensionName: String = "",
    val standard: String = "",
    val measured: String = ""
)

/** 检验判定。不合格必须给出至少一条三字段齐全的尺寸明细。 */
@Composable
fun DebugInspectDialog(
    onConfirm: (String, List<DebugDefectRequest>, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var result by remember { mutableStateOf("QUALIFIED") }
    var defects by remember { mutableStateOf(listOf(DefectDraft())) }
    var remark by remember { mutableStateOf("") }

    val unqualified = result == "UNQUALIFIED"
    val defectsValid = !unqualified || defects.any {
        it.dimensionName.isNotBlank() && it.standard.isNotBlank() && it.measured.isNotBlank()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("检验判定") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                listOf("QUALIFIED" to "合格", "UNQUALIFIED" to "不合格").forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { result = option.first }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = result == option.first,
                            onClick = { result = option.first }
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(option.second, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (unqualified) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "不合格尺寸明细（至少一条，三项都要填）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    defects.forEachIndexed { index, draft ->
                        Spacer(Modifier.height(8.dp))
                        FormTextField(
                            value = draft.dimensionName,
                            onValueChange = { value ->
                                defects = defects.toMutableList().also {
                                    it[index] = draft.copy(dimensionName = value)
                                }
                            },
                            label = "尺寸名称",
                            required = true,
                            maxLength = 100
                        )
                        Spacer(Modifier.height(6.dp))
                        FormTextField(
                            value = draft.standard,
                            onValueChange = { value ->
                                defects = defects.toMutableList().also {
                                    it[index] = draft.copy(standard = value)
                                }
                            },
                            label = "标准值",
                            required = true,
                            maxLength = 100
                        )
                        Spacer(Modifier.height(6.dp))
                        FormTextField(
                            value = draft.measured,
                            onValueChange = { value ->
                                defects = defects.toMutableList().also {
                                    it[index] = draft.copy(measured = value)
                                }
                            },
                            label = "实测值",
                            required = true,
                            maxLength = 100
                        )
                        if (defects.size > 1) {
                            TextButton(onClick = {
                                defects = defects.filterIndexed { i, _ -> i != index }
                            }) { Text("删除这一条") }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    TextButton(onClick = { defects = defects + DefectDraft() }) {
                        Text("新增一条明细")
                    }
                }

                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = "判定说明",
                    singleLine = false,
                    minLines = 2,
                    maxLength = 1000
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val rows = if (unqualified) {
                        defects
                            .filter {
                                it.dimensionName.isNotBlank() &&
                                    it.standard.isNotBlank() &&
                                    it.measured.isNotBlank()
                            }
                            .map {
                                DebugDefectRequest(
                                    dimensionName = it.dimensionName.trim(),
                                    standard = it.standard.trim(),
                                    measured = it.measured.trim()
                                )
                            }
                    } else {
                        emptyList()
                    }
                    onConfirm(result, rows, remark.trim().takeIf { it.isNotEmpty() })
                },
                enabled = defectsValid
            ) { Text("提交") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 追加纠错轮：选被纠错的轮次、纠错类型与原因。 */
@Composable
fun DebugCorrectionDialog(
    rounds: List<DebugRoundDto>,
    onConfirm: (Int, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val judged = rounds.filter { !it.inspectionResult.isNullOrBlank() }
    var relatedRoundNo by remember { mutableStateOf(judged.firstOrNull()?.roundNo) }
    var correctionType by remember { mutableStateOf("EXECUTE") }
    var reason by remember { mutableStateOf("") }

    val canSubmit = relatedRoundNo != null && reason.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("追加纠错轮") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (judged.isEmpty()) {
                    Text(
                        text = "没有已判定的轮次，无法追加纠错。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        text = "被纠错的轮次",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    judged.forEach { round ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { relatedRoundNo = round.roundNo }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = relatedRoundNo == round.roundNo,
                                onClick = { relatedRoundNo = round.roundNo }
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "第 ${round.roundNo} 轮 · ${Labels.inspectionResult(round.inspectionResult)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "纠错类型",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf("EXECUTE" to "执行轮纠错", "INSPECT" to "检验轮纠错").forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { correctionType = option.first }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = correctionType == option.first,
                            onClick = { correctionType = option.first }
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(option.second, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = "纠错原因",
                    required = true,
                    singleLine = false,
                    minLines = 3,
                    maxLength = 1000
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    relatedRoundNo?.let { onConfirm(it, correctionType, reason.trim()) }
                },
                enabled = canSubmit
            ) { Text("提交") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
