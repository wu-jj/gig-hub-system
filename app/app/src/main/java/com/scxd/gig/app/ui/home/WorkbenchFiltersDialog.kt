package com.scxd.gig.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.WorkbenchFilters
import com.scxd.gig.app.ui.common.ChoiceDialog
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.PickerField
import java.time.LocalDate

@Composable
internal fun WorkbenchFiltersDialog(
    filters: WorkbenchFilters,
    people: List<UserAccountDto>,
    peopleError: String?,
    onApply: (WorkbenchFilters) -> Unit,
    onClose: () -> Unit
) {
    var from by rememberSaveable { mutableStateOf(filters.from.orEmpty()) }
    var to by rememberSaveable { mutableStateOf(filters.to.orEmpty()) }
    var machine by rememberSaveable { mutableStateOf(filters.machine.orEmpty()) }
    var assignee by rememberSaveable { mutableStateOf(filters.assigneeId) }
    var process by rememberSaveable { mutableStateOf(filters.process.orEmpty()) }
    var preparation by rememberSaveable { mutableStateOf(filters.preparationStatus) }
    var product by rememberSaveable { mutableStateOf(filters.product.orEmpty()) }
    var faultType by rememberSaveable { mutableStateOf(filters.faultType.orEmpty()) }
    var orderNo by rememberSaveable { mutableStateOf(filters.orderNo.orEmpty()) }
    var pickPerson by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("组合筛选") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormTextField(from, { from = it }, "开始日期", placeholder = "YYYY-MM-DD")
                FormTextField(to, { to = it }, "结束日期", placeholder = "YYYY-MM-DD")
                FormTextField(machine, { machine = it }, "机台编号或名称")
                PickerField("执行人员", people.firstOrNull { it.id == assignee }?.displayLabel
                    ?: assignee?.toString() ?: "全部", onClick = { pickPerson = true })
                peopleError?.let { Text("人员列表读取失败：$it") }
                FormTextField(product, { product = it }, "调试产品型号")
                FormTextField(process, { process = it }, "工序名称")
                Text("调试准备状态")
                listOf(null, "UNFINISHED", "COMPLETED").forEach { option ->
                    FilterChip(
                        selected = preparation == option,
                        onClick = { preparation = option },
                        label = { Text(option?.let(Labels::preparationStatus) ?: "不限") }
                    )
                }
                FormTextField(faultType, { faultType = it }, "维修故障类型编码")
                FormTextField(orderNo, { orderNo = it }, "工单号关键词")
                error?.let { Text(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val start = from.trim().takeIf(String::isNotEmpty)
                val end = to.trim().takeIf(String::isNotEmpty)
                val candidate = WorkbenchFilters(
                    from = start, to = end, machine = machine.optional(), assigneeId = assignee,
                    process = process.optional(), preparationStatus = preparation, orderNo = orderNo.optional(),
                    product = product.optional(), faultType = faultType.optional()
                )
                error = validateWorkbenchDates(start, end) ?: validateWorkbenchDimensions(candidate)
                if (error == null) onApply(candidate)
            }) { Text("应用") }
        },
        dismissButton = {
            TextButton(onClick = { onApply(WorkbenchFilters()) }) { Text("清空筛选") }
        }
    )

    if (pickPerson) {
        val options = listOf(UserAccountDto(displayName = "全部人员")) + people
        ChoiceDialog(
            title = "执行人员",
            options = options,
            selected = options.firstOrNull { it.id == assignee },
            label = { it.displayLabel },
            onSelect = { assignee = it.id; pickPerson = false },
            onDismiss = { pickPerson = false }
        )
    }
}

internal fun validateWorkbenchDates(from: String?, to: String?): String? {
    val start = from?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val end = to?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    return when {
        (from != null && start == null) || (to != null && end == null) -> "日期格式应为 YYYY-MM-DD"
        start != null && end != null && start.isAfter(end) -> "开始日期不能晚于结束日期"
        else -> null
    }
}

internal fun validateWorkbenchDimensions(filters: WorkbenchFilters): String? =
    if (filters.debugOnly() && filters.repairOnly()) "调试专属条件和维修故障类型不能同时筛选" else null

private fun String.optional(): String? = trim().takeIf(String::isNotEmpty)
