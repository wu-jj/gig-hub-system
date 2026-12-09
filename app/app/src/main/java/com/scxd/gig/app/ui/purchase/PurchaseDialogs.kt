package com.scxd.gig.app.ui.purchase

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
 * 采购审批。
 *
 * 驳回必须写明原因：申请人是照着原因改单重提的，原因为空等于让对方猜。
 * 批准时原因可留空——服务端对批准不强制说明。
 */
@Composable
fun PurchaseApproveDialog(
    onConfirm: (String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var result by remember { mutableStateOf(RESULT_APPROVED) }
    var reason by remember { mutableStateOf("") }

    val rejected = result == RESULT_REJECTED
    val canSubmit = !rejected || reason.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("采购审批") },
        text = {
            Column {
                listOf(
                    RESULT_APPROVED to "批准",
                    RESULT_REJECTED to "驳回"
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
                    text = if (rejected) {
                        "驳回不会结束待料，申请人可以改单后在同一采购组里重提新版本。"
                    } else {
                        "批准后由维修主管登记采购，采购单进入采购中。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = if (rejected) "驳回原因" else "审批说明",
                    required = rejected,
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

private const val RESULT_APPROVED = "APPROVED"
private const val RESULT_REJECTED = "REJECTED"
