package com.scxd.gig.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.core.util.TimeUtil
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val ISO_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

/**
 * 日期时间选择。
 *
 * 对外的值始终是后端能解析的 ISO 本地时间（yyyy-MM-ddTHH:mm:ss），
 * 不带时区偏移——后端 LocalDateTime.parse 不接受偏移量。
 */
@Composable
fun DateTimeField(
    label: String,
    value: String?,
    onValueChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
    required: Boolean = false
) {
    var showPicker by remember { mutableStateOf(false) }
    val parsed = TimeUtil.parse(value)

    PickerField(
        label = label,
        value = parsed?.let { TimeUtil.display(value) },
        placeholder = "未设置",
        required = required,
        onClick = { showPicker = true },
        modifier = modifier
    )

    if (showPicker) {
        DateTimePickerDialog(
            initial = parsed,
            onConfirm = { chosen ->
                showPicker = false
                onValueChange(chosen.format(ISO_FORMAT))
            },
            onClear = {
                showPicker = false
                onValueChange(null)
            },
            onDismiss = { showPicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimePickerDialog(
    initial: LocalDateTime?,
    onConfirm: (LocalDateTime) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.toLocalDate()?.toEpochDay()?.times(86_400_000L)
    )
    var hourText by remember { mutableStateOf((initial?.hour ?: 18).toString()) }
    var minuteText by remember { mutableStateOf((initial?.minute ?: 0).toString()) }

    val hour = hourText.toIntOrNull()?.takeIf { it in 0..23 }
    val minute = minuteText.toIntOrNull()?.takeIf { it in 0..59 }

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = hour != null && minute != null,
                onClick = {
                    val millis = state.selectedDateMillis
                    if (millis == null || hour == null || minute == null) {
                        onDismiss()
                    } else {
                        // DatePicker 的毫秒值按 UTC 零点计，取日期时必须按 UTC 解释，否则会差一天。
                        val date = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                        onConfirm(LocalDateTime.of(date, LocalTime.of(hour, minute)))
                    }
                }
            ) { Text("确定") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onClear) { Text("清除") }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            DatePicker(state = state)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = hourText,
                    onValueChange = { if (it.length <= 2) hourText = it },
                    label = { Text("时（0-23）") },
                    singleLine = true,
                    isError = hour == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.height(0.dp))
                OutlinedTextField(
                    value = minuteText,
                    onValueChange = { if (it.length <= 2) minuteText = it },
                    label = { Text("分（0-59）") },
                    singleLine = true,
                    isError = minute == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = "时间按设备本地时间记录，服务端不做时区换算。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
