package com.scxd.gig.app.ui.common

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
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.UserAccountDto

/**
 * 派发与派工共用的弹窗。
 * 指定派发必须选人；随机派发由服务端在候选范围内抽取，端侧不指定人选。
 */
@Composable
fun DispatchDialog(
    title: String,
    descriptionLabel: String,
    descriptionRequired: Boolean,
    candidates: List<UserAccountDto>,
    confirmText: String = "提交",
    initialAssigneeId: Long? = null,
    onConfirm: (String, Long?, String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var assignType by remember(initialAssigneeId) {
        mutableStateOf("DESIGNATED")
    }
    var selectedId by remember(initialAssigneeId) { mutableStateOf(initialAssigneeId) }
    // 异步候选返回后再确认原执行人是否可选，不把已停用人员或旧候选带入请求。
    val assigneeId = selectedId?.takeIf { id -> candidates.any { it.id == id } }
    var description by remember { mutableStateOf("") }
    var remark by remember { mutableStateOf("") }

    val designated = assignType == "DESIGNATED"
    val descriptionOk = !descriptionRequired || description.trim().isNotEmpty()
    val canSubmit = descriptionOk && (!designated || assigneeId != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "派发方式",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf("DESIGNATED" to "指定人员", "RANDOM" to "随机派发").forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { assignType = option.first }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = assignType == option.first,
                            onClick = { assignType = option.first }
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(option.second, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (designated) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "指定人员",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (candidates.isEmpty()) {
                        Text(
                            text = "没有可选人员，请检查候选接口或改用随机派发。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        candidates.forEach { candidate ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedId = candidate.id }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = assigneeId == candidate.id,
                                    onClick = { selectedId = candidate.id }
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = candidate.displayLabel,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = descriptionLabel,
                    required = descriptionRequired,
                    singleLine = false,
                    minLines = 3,
                    maxLength = 1000
                )
                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = "备注",
                    singleLine = false,
                    minLines = 2,
                    maxLength = 1000
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        assignType,
                        if (designated) assigneeId else null,
                        description.trim(),
                        remark.trim().takeIf { it.isNotEmpty() }
                    )
                },
                enabled = canSubmit
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 补拍：必须指定被补拍的原附件并写明原因。 */
@Composable
fun SupplementDialog(
    originals: List<AttachmentDto>,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var originalNo by remember { mutableStateOf(originals.firstOrNull()?.attachmentNo) }
    var reason by remember { mutableStateOf("") }
    val canSubmit = originalNo != null && reason.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("补拍") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (originals.isEmpty()) {
                    Text(
                        text = "当前没有可补拍的已确认照片。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        text = "被补拍的原照片",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    originals.forEach { attachment ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { originalNo = attachment.attachmentNo }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = originalNo == attachment.attachmentNo,
                                onClick = { originalNo = attachment.attachmentNo }
                            )
                            Spacer(Modifier.width(4.dp))
                            Column {
                                Text(
                                    text = "${Labels.attachmentStage(attachment.stage)} · ${attachment.attachmentNo}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = TimeUtil.display(attachment.shotAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = "补拍原因",
                    required = true,
                    singleLine = false,
                    minLines = 3,
                    maxLength = 1000
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { originalNo?.let { onConfirm(it, reason.trim()) } },
                enabled = canSubmit
            ) { Text("去拍照") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
