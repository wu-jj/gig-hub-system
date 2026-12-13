package com.scxd.gig.app.ui.statistics

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.data.model.StatisticsFilters
import com.scxd.gig.app.ui.common.ChoiceDialog
import com.scxd.gig.app.ui.common.ListFilterDialog
import com.scxd.gig.app.ui.common.PickerField
import java.time.LocalDate
import java.util.Locale

private val debugStatuses = listOf("", "PENDING_PREP", "WAIT_ACCEPT", "DEBUGGING", "WAIT_INSPECT", "REWORKING", "QUALIFIED", "VOIDED")
private val repairStatuses = listOf("", "WAIT_ACCEPT", "ACCEPTED", "WAIT_COORDINATION", "WAIT_HANDOVER", "REPAIRING",
    "PURCHASING", "WAIT_CONFIRM", "REWORKING", "SUCCESS", "VOIDED")

internal fun statusLabel(debug: Boolean, value: String): String = when {
    value.isBlank() -> "全部状态"
    debug -> Labels.debugStatus(value)
    else -> Labels.repairStatus(value)
}

/** 在摘要和明细上同时展示实际查询条件，避免更改草稿后误读原结果。 */
internal fun StatisticsFilters.description(debug: Boolean): String = buildList {
    if (status.isNotEmpty()) add(statusLabel(debug, status))
    if (assignee.isNotBlank()) add("人员 #$assignee")
    if (lineId.isNotBlank()) add("产线 #$lineId")
    if (machine.isNotBlank()) add("机台 $machine")
    if (product.isNotBlank()) add("产品 $product")
    if (process.isNotBlank()) add("工序 $process")
    if (faultType.isNotBlank()) add("故障 $faultType")
}.joinToString(" · ")

/** 个人视角不提供他人编号输入，工作状态使用对应业务线的枚举。 */
@Composable
internal fun StatisticsFilterDialog(
    debug: Boolean,
    workshop: Boolean,
    applied: StatisticsFilters,
    onClose: () -> Unit,
    onApply: (StatisticsFilters) -> Unit
) {
    var draft by rememberSaveable { mutableStateOf(applied) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    ListFilterDialog(
        onClose = onClose,
        onReset = { draft = StatisticsFilters(applied.date, applied.period) },
        onApply = { draft.validationError().also { if (it == null) onApply(draft) } }
    ) {
        PickerField("当前状态", statusLabel(debug, draft.status), { selecting = true })
        if (selecting) {
            ChoiceDialog("当前状态", if (debug) debugStatuses else repairStatuses, draft.status,
                label = { statusLabel(debug, it) },
                onSelect = { draft = draft.copy(status = it); selecting = false },
                onDismiss = { selecting = false })
        }
        if (workshop) Field(if (debug) "首派人员编号" else "主修人员编号", draft.assignee) { draft = draft.copy(assignee = it) }
        Field("机台编码或名称", draft.machine) { draft = draft.copy(machine = it) }
        if (debug) {
            Field("产线编号", draft.lineId) { draft = draft.copy(lineId = it) }
            Field("产品型号", draft.product) { draft = draft.copy(product = it) }
            Field("工序名称", draft.process) { draft = draft.copy(process = it) }
        } else {
            Field("故障类型", draft.faultType) { draft = draft.copy(faultType = it) }
        }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}

/** 日、月共用同一锚点。选择月时仍可切换到该日，周期边界交由服务端业务日历计算。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PeriodFields(filters: StatisticsFilters, onApply: (StatisticsFilters) -> Unit) {
    var selecting by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            PeriodField("周期", if (filters.period == "MONTH") "按月" else "按日") { selecting = true }
            DropdownMenu(expanded = selecting, onDismissRequest = { selecting = false },
                containerColor = MaterialTheme.colorScheme.surface) {
                listOf("DAY" to "按日", "MONTH" to "按月").forEach { (period, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = {
                        selecting = false
                        onApply(filters.copy(period = period))
                    })
                }
            }
        }
        Column(Modifier.weight(1f)) {
            // 日期框按原型用斜线，标题和请求仍使用服务端的 ISO 日期。
            PeriodField("日期", filters.date.replace('-', '/'), calendar = true) { picking = true }
        }
    }
    if (!picking) return
    // 日历组件以 UTC 午夜表示本地日期，按纪元日换算避免设备时区造成前后偏移。
    val date = remember(filters.date) {
        DatePickerState(locale = Locale.SIMPLIFIED_CHINESE,
            initialSelectedDateMillis = LocalDate.parse(filters.date).toEpochDay() * 86_400_000L)
    }
    DatePickerDialog(onDismissRequest = { picking = false }, confirmButton = {
        TextButton(enabled = date.selectedDateMillis != null, onClick = {
            date.selectedDateMillis?.let { onApply(filters.copy(date = LocalDate.ofEpochDay(it / 86_400_000L).toString())) }
            picking = false
        }) { Text("确定") }
    }, dismissButton = { TextButton({ picking = false }) { Text("取消") } }) {
        val config = LocalConfiguration.current
        val chinese = remember(config) { Configuration(config).apply { setLocale(Locale.SIMPLIFIED_CHINESE) } }
        CompositionLocalProvider(LocalConfiguration provides chinese) {
            DatePicker(state = date, title = {
                Text("选择统计日期", Modifier.padding(start = 24.dp, top = 16.dp))
            })
        }
    }
}

@Composable
private fun PeriodField(label: String, value: String, calendar: Boolean = false, open: () -> Unit) {
    Text(label, fontSize = 12.sp, lineHeight = 17.sp, color = statColor(0xFF50637A))
    Spacer(Modifier.height(5.dp))
    Surface(Modifier.fillMaxWidth().clickable(onClick = open), shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, statColor(0xFFC7D5E5, MaterialTheme.colorScheme.outline))) {
        Row(Modifier.heightIn(min = 42.dp).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(value, Modifier.weight(1f), fontSize = 14.sp)
            if (calendar) Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(15.dp))
            else Text("▾", fontSize = 12.sp)
        }
    }
}
