package com.scxd.gig.app.ui.common

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

internal fun String?.filterText(): String? = this?.trim()?.takeIf(String::isNotEmpty)

/** 日期均为服务端自然日，允许只填一端，起止日都包含在内。 */
internal fun dateRangeError(label: String, from: String?, to: String?): String? {
    val start = from.filterText()
    val end = to.filterText()
    val dates = listOfNotNull(start, end)
    return when {
        dates.any { it.length != 10 || runCatching { LocalDate.parse(it) }.isFailure } ->
            "${label}格式应为 YYYY-MM-DD"
        start != null && end != null && start > end -> "${label}开始日期不能晚于结束日期"
        else -> null
    }
}

@Composable
internal fun ListFilterDialog(
    onClose: () -> Unit,
    onReset: () -> Unit,
    onApply: () -> String?,
    fields: @Composable () -> Unit
) {
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("组合筛选") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields()
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { error = onApply() }) { Text("应用") } },
        dismissButton = {
            TextButton(onClick = onReset) { Text("清空筛选") }
            TextButton(onClick = onClose) { Text("取消") }
        }
    )
}

@Composable
internal fun DateFilterFields(
    label: String, from: String?, to: String?, onFrom: (String) -> Unit, onTo: (String) -> Unit
) {
    DateFilterField("${label}起", from, onFrom)
    DateFilterField("${label}止", to, onTo)
}

/** 现场按日历选日期。起止日期可分别清除，日期选择器的毫秒值始终按 UTC 零点转换。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateFilterField(label: String, value: String?, onChange: (String) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    PickerField(label, value, placeholder = "不限", onClick = { picking = true })
    if (!picking) return
    val initial = value.filterText()?.let { LocalDate.parse(it) } ?: LocalDate.now()
    val state = remember(initial) {
        DatePickerState(
            locale = Locale.SIMPLIFIED_CHINESE,
            initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
    }
    DatePickerDialog(
        onDismissRequest = { picking = false },
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let { onChange(LocalDate.ofEpochDay(it / 86_400_000L).toString()) }
                picking = false
            }) { Text("确定") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onChange(""); picking = false }) { Text("清除") }
                TextButton(onClick = { picking = false }) { Text("取消") }
            }
        }
    ) {
        // 日历标题和星期另读界面语言。只在本弹窗内使用中文，保留手机的全局设置。
        val config = LocalConfiguration.current
        val chinese = remember(config) { Configuration(config).apply { setLocale(Locale.SIMPLIFIED_CHINESE) } }
        CompositionLocalProvider(LocalConfiguration provides chinese) {
            DatePicker(state = state, title = { Text(label, modifier = Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }
}

@Composable
internal fun <T> FilterChoice(label: String, value: T?, options: Map<T, String>, select: (T?) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    fun display(id: T?): String = if (id == null) "不限" else options[id] ?: id.toString()
    PickerField(label, display(value), onClick = { picking = true })
    if (picking) {
        ChoiceDialog(
            title = label, options = listOf(null) + options.keys, selected = value,
            label = { display(it) }, onDismiss = { picking = false },
            onSelect = { select(it); picking = false }
        )
    }
}

/** 接口逐页返回单据；后续页可能仍有同一天的单，避免把当前数量误报为全天总数。 */
@Composable
private fun DateGroupHeader(day: ListDateGroup, count: Int, hasMore: Boolean, collapsed: Boolean,
                            unit: String, showKind: Boolean, toggle: () -> Unit) {
    val date = remember(day.date) { day.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }
    val today = LocalDate.now(java.time.ZoneId.of("Asia/Hong_Kong"))
    val quantity = if (hasMore) "已加载 $count $unit" else "$count $unit"
    Surface(onClick = toggle, shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (date == today) Text("今天", color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Column {
                Text(day.date ?: day.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                if (showKind && date != null) Text(day.kind, fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(date?.let { "周" + "一二三四五六日"[it.dayOfWeek.value - 1] }.orEmpty(),
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(quantity + if (collapsed) "  展开 ▾" else "  收起 ▴", fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun String.invalidFilterId(): Boolean =
    isNotBlank() && (trim().toLongOrNull() ?: 0L) <= 0L

/** 无资料权限时优先从当前可见工单选人或产线，仍可按未加载的历史编号精确查询。 */
@Composable
internal fun IdFilter(
    label: String, value: String, options: Map<Long, String>,
    visible: Map<Long, String> = emptyMap(), onChange: (String) -> Unit
) {
    val choices = visible + options
    var manual by rememberSaveable { mutableStateOf(false) }
    if (choices.isNotEmpty() && !manual) {
        FilterChoice(label, value.toLongOrNull(), choices) { onChange(it?.toString().orEmpty()) }
    } else {
        FormTextField(value, onChange, "${label}编号", keyboardType = KeyboardType.Number)
    }
    if (options.isEmpty() && visible.isNotEmpty()) {
        TextButton(onClick = { manual = !manual }) {
            Text(if (manual) "从已加载的工单选择" else "按其他${label}编号查询")
        }
    }
}

internal data class ListDateGroup(val kind: String, val date: String?) {
    val title get() = "$kind ${date ?: "日期未知"}"
}

/** 分页期间若新增单据导致同一条目跨页出现，只计一次。 */
internal fun <T> List<T>.groupedByDate(group: (T) -> ListDateGroup, key: (T) -> String) =
    distinctBy(key).groupBy(group).entries.sortedByDescending { it.key.date }

/** 默认展开今天，历史组只记录用户主动切换过的日期。 */
internal fun <T> LazyListScope.dateGroups(
    list: PagedState<T>,
    toggled: List<String>,
    onToggle: (List<String>) -> Unit,
    group: (T) -> ListDateGroup,
    key: (T) -> String,
    unit: String = "单",
    card: @Composable (T) -> Unit
) {
    val today = LocalDate.now(java.time.ZoneId.of("Asia/Hong_Kong")).toString()
    // 同一天可能同时出现未派单和已派单，标明分组依据，避免混淆两组单据。
    val groups = list.items.groupedByDate(group, key)
    val showKind = groups.map { it.key.kind }.distinct().size > 1
    groups.forEach { (day, rows) ->
        val title = day.title
        val changed = title in toggled
        val expanded = (day.date == today) != changed
        item(key = "date-$title") {
            DateGroupHeader(day, rows.size, list.hasMore, !expanded, unit, showKind) {
                onToggle(if (changed) toggled - title else toggled + title)
            }
        }
        if (expanded) items(rows, key = key) { card(it) }
    }
}
