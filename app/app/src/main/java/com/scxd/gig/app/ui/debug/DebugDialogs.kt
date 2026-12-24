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

/** 拍摄和取消均会离开弹窗，由原单详情保留填写进度。 */
data class FeedbackDraft(
    val selected: Set<DebugPreparationItem> = emptySet(),
    val description: String = "",
    val editing: Boolean = true
) {
    val canSubmit: Boolean get() = selected.isNotEmpty() && description.isNotBlank()
}

/** 现场准备反馈至少选择一个缺项，情况说明必填，准备反馈照选填。 */
@Composable
internal fun DebugFeedbackDialog(
    form: FeedbackDraft,
    photoCount: Int,
    photoPending: Boolean,
    notice: String?,
    onChange: (FeedbackDraft) -> Unit,
    onCapture: (() -> Unit)?,
    onConfirm: (List<String>, String) -> Unit,
    onDismiss: () -> Unit
) {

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
                PreparationChecks(form.selected, enabled = true) { item, checked ->
                    onChange(form.copy(selected = if (checked) form.selected + item else form.selected - item))
                }
                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = form.description,
                    onValueChange = { onChange(form.copy(description = it)) },
                    label = "情况说明",
                    required = true,
                    singleLine = false,
                    minLines = 3,
                    maxLength = 1000
                )
                if (onCapture != null) {
                    TextButton(onClick = onCapture) { Text("拍准备反馈照（选填）") }
                }
                if (photoCount > 0) Text("本次准备反馈照已同步 $photoCount 张")
                if (notice != null) Text(notice, color = MaterialTheme.colorScheme.error)
                if (photoPending) {
                    Text("准备反馈照尚未同步，处理后可继续填写。")
                    TextButton(onClick = { onChange(form.copy(editing = false)) }) {
                        Text("保留草稿，去处理待同步照片")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        DebugPreparationItem.entries.filter { it in form.selected }.map { it.missingItem },
                        form.description.trim()
                    )
                },
                enabled = form.canSubmit && !photoPending
            ) { Text("提交") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 每一条已新增的尺寸都须完整，避免提交时默默丢掉半填的检验数据。 */
data class DefectDraft(
    val dimensionName: String = "",
    val standard: String = "",
    val measured: String = ""
) {
    val complete: Boolean get() = dimensionName.isNotBlank() && standard.isNotBlank() && measured.isNotBlank()
}

internal fun canSubmitInspection(result: String, defects: List<DefectDraft>): Boolean = when (result) {
    "QUALIFIED" -> true
    "UNQUALIFIED" -> defects.isNotEmpty() && defects.all { it.complete }
    else -> false
}

/** 本轮检验草稿随详情页保留，拍照和刷新时不清空已填的尺寸。 */
data class InspectionDraft(
    val result: String = "",
    val defects: List<DefectDraft> = listOf(DefectDraft()),
    val remark: String = ""
) {
    internal fun canCaptureEvidence(actions: DebugActions) =
        result == "UNQUALIFIED" && actions.inspect && actions.evidencePhoto

    /** 每个输入框只更新所在行，其他行的未提交内容原样保留。 */
    fun updateRow(index: Int, row: DefectDraft) =
        copy(defects = defects.toMutableList().also { it[index] = row })
}

/** 检验判定。不合格必须给出至少一条三字段齐全的尺寸明细，佐证照片选填。 */
@Composable
internal fun DebugInspectDialog(
    form: InspectionDraft,
    actions: DebugActions,
    onChange: (InspectionDraft) -> Unit,
    onCapture: () -> Unit,
    onConfirm: (String, List<DebugDefectRequest>, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val (result, defects, remark) = form

    val unqualified = result == "UNQUALIFIED"
    val canSubmit = canSubmitInspection(result, defects)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("检验判定") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                OrderOption("合格", "完成本轮检验并结单", result == "QUALIFIED", true) {
                    onChange(form.copy(result = "QUALIFIED"))
                }
                Spacer(Modifier.height(8.dp))
                OrderOption("不合格", "登记不合格尺寸，退回返工", unqualified, true) {
                    onChange(form.copy(result = "UNQUALIFIED"))
                }

                if (unqualified) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "至少一条尺寸明细，每条均需填完整。未使用的明细请删除。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    defects.forEachIndexed { index, draft ->
                        Spacer(Modifier.height(8.dp))
                        Text("尺寸 ${index + 1}", style = MaterialTheme.typography.titleSmall)
                        FormTextField(
                            value = draft.dimensionName,
                            onValueChange = { value ->
                                onChange(form.updateRow(index, draft.copy(dimensionName = value)))
                            },
                            label = "尺寸名称",
                            required = true,
                            maxLength = 100
                        )
                        Spacer(Modifier.height(6.dp))
                        FormTextField(
                            value = draft.standard,
                            onValueChange = { value ->
                                onChange(form.updateRow(index, draft.copy(standard = value)))
                            },
                            label = "标准值",
                            required = true,
                            maxLength = 100
                        )
                        Spacer(Modifier.height(6.dp))
                        FormTextField(
                            value = draft.measured,
                            onValueChange = { value ->
                                onChange(form.updateRow(index, draft.copy(measured = value)))
                            },
                            label = "实测值",
                            required = true,
                            maxLength = 100
                        )
                        if (defects.size > 1) {
                            TextButton(onClick = {
                                onChange(form.copy(defects = defects.filterIndexed { i, _ -> i != index }))
                            }) { Text("删除这一条") }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    TextButton(onClick = { onChange(form.copy(defects = defects + DefectDraft())) }) {
                        Text("新增一条明细")
                    }
                    if (form.canCaptureEvidence(actions)) {
                        TextButton(onClick = onCapture) { Text("拍检验佐证（选填，最多一张）") }
                    } else if (actions.evidenceUploaded) {
                        Text("本轮检验佐证已上传", style = MaterialTheme.typography.bodySmall)
                    }
                }

                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = remark,
                    onValueChange = { onChange(form.copy(remark = it)) },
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
                        defects.map {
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
                enabled = canSubmit
            ) { Text(when (result) {
                "QUALIFIED" -> "确认合格"
                "UNQUALIFIED" -> "退回返工"
                else -> "提交判定"
            }) }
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
