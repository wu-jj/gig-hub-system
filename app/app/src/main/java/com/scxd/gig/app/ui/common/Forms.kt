package com.scxd.gig.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/**
 * 文本输入。
 * 长度上限在输入侧就截断：后端对描述类字段是 @Size(max=1000)，
 * 让用户写超了再被拒，不如一开始就不让写超。
 */
@Composable
fun FormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    required: Boolean = false,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    maxLength: Int? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    modifier: Modifier = Modifier
) {
    val placeholderContent: (@Composable () -> Unit)? = if (placeholder != null) {
        { Text(placeholder) }
    } else {
        null
    }
    val supportingContent: (@Composable () -> Unit)? = when {
        supportingText != null -> {
            { Text(supportingText) }
        }

        maxLength != null -> {
            { Text("${value.length}/$maxLength") }
        }

        else -> null
    }

    OutlinedTextField(
        value = value,
        onValueChange = { next ->
            if (maxLength == null || next.length <= maxLength) onValueChange(next)
        },
        label = { Text(if (required) "$label *" else label) },
        placeholder = placeholderContent,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        enabled = enabled,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        supportingText = supportingContent,
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * 选择型字段。
 * 不用下拉菜单：现场设备屏幕小、戴手套操作，弹窗单选更容易点准。
 */
@Composable
fun PickerField(
    label: String,
    value: String?,
    onClick: () -> Unit,
    placeholder: String = "请选择",
    required: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(4.dp),
        color = Color.Transparent
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = if (required) "$label *" else label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value?.takeIf { it.isNotBlank() } ?: placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (value.isNullOrBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
