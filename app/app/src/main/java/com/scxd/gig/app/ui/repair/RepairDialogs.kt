package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.scxd.gig.app.ui.common.FormTextField

/**
 * 主任维修确认。
 *
 * 返工必须写明原因；维修成功时原因可留空——服务端对成功不强制说明。
 */
@Composable
fun RepairConfirmDialog(
    onConfirm: (String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var result by remember { mutableStateOf(RESULT_SUCCESS) }
    var reason by remember { mutableStateOf("") }

    val rework = result == RESULT_REWORK
    val canSubmit = !rework || reason.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("维修确认") },
        text = {
            Column {
                listOf(
                    RESULT_SUCCESS to "维修成功",
                    RESULT_REWORK to "退回返工"
                ).forEach { option ->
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

                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (rework) {
                        "返工会保留本轮结论并给原维修员追加新轮，原因必填。"
                    } else {
                        "确认成功后单据结单，修复周期以确认时间为准。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = if (rework) "返工原因" else "确认说明",
                    required = rework,
                    singleLine = false,
                    minLines = 3,
                    maxLength = 1000
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(result, reason.trim().takeIf { it.isNotEmpty() }) },
                enabled = canSubmit
            ) { Text("提交") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private const val RESULT_SUCCESS = "SUCCESS"
private const val RESULT_REWORK = "REWORK"
