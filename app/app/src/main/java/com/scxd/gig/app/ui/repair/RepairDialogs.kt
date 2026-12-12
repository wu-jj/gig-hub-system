package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.debug.OrderOption

/**
 * 维修验收。
 *
 * 返工必须写明原因；维修成功时原因可留空——服务端对成功不强制说明。
 */
@Composable
fun RepairConfirmDialog(
    onConfirm: (String, String?) -> Unit,
    onDismiss: () -> Unit,
    initialRework: Boolean = false
) {
    var result by remember { mutableStateOf(if (initialRework) RESULT_REWORK else RESULT_SUCCESS) }
    var reason by remember { mutableStateOf("") }

    val rework = result == RESULT_REWORK
    val canSubmit = !rework || reason.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("维修验收") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OrderOption("维修成功", "确认后结单，修复周期以确认时间为准", !rework, true) {
                    result = RESULT_SUCCESS
                }
                Spacer(Modifier.height(8.dp))
                OrderOption("退回返工", "保留本轮结论，填写原因后追加返工轮", rework, true) {
                    result = RESULT_REWORK
                }
                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = if (rework) "返工原因" else "验收说明",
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
            ) { Text(if (rework) "退回返工" else "确认成功") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private const val RESULT_SUCCESS = "SUCCESS"
private const val RESULT_REWORK = "REWORK"
