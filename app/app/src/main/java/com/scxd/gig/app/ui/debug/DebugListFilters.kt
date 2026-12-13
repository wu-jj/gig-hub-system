package com.scxd.gig.app.ui.debug

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.ui.common.DateFilterFields
import com.scxd.gig.app.ui.common.FilterChoice
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.IdFilter
import com.scxd.gig.app.ui.common.ListFilterDialog
import com.scxd.gig.app.ui.common.ListDateGroup
import com.scxd.gig.app.ui.common.WorkerOrderListMode
import com.scxd.gig.app.ui.common.dateRangeError
import com.scxd.gig.app.ui.common.filterText
import com.scxd.gig.app.ui.common.invalidFilterId

/** 首次派单与创建即使在同一天，也必须分开统计。 */
internal fun DebugOrderDto.dateGroup(): ListDateGroup {
    val created = groupBy == "CREATED" || (groupBy == null && firstDispatchedAt == null)
    val date = groupDate ?: (if (created) createdTime else firstDispatchedAt)?.take(10)
    return ListDateGroup(if (created) "创建日期（未派单）" else "首次派单", date)
}

internal fun DebugListViewModel.UiState.query(mode: WorkerOrderListMode, me: Long?) = filters.copy(
    status = status,
    assigneeId = if (mineOnly || mode != WorkerOrderListMode.GENERAL) me else filters.assigneeId,
    keyword = keyword.filterText(),
    excludeWaitAccept = true.takeIf { mode.excludeWaitAccept }
)

@Composable
internal fun DebugListFilters(
    state: DebugListViewModel.UiState, general: Boolean, onClose: () -> Unit, apply: (DebugQueryBody) -> Unit
) {
    val filters = state.filters
    var product by rememberSaveable { mutableStateOf(filters.product.orEmpty()) }
    var process by rememberSaveable { mutableStateOf(filters.process.orEmpty()) }
    var machine by rememberSaveable { mutableStateOf(filters.machine.orEmpty()) }
    var line by rememberSaveable { mutableStateOf(filters.lineId?.toString().orEmpty()) }
    var worker by rememberSaveable { mutableStateOf(filters.assigneeId?.toString().orEmpty()) }
    var preparation by rememberSaveable { mutableStateOf(filters.preparationStatus) }
    var from by rememberSaveable { mutableStateOf(filters.dispatchedFrom) }
    var to by rememberSaveable { mutableStateOf(filters.dispatchedTo) }
    var createdFrom by rememberSaveable { mutableStateOf(filters.createdFrom) }
    var createdTo by rememberSaveable { mutableStateOf(filters.createdTo) }
    ListFilterDialog(onClose, { apply(DebugQueryBody()) }, onApply = {
        val error = dateRangeError("派单日期", from, to) ?: dateRangeError("创建日期", createdFrom, createdTo)
        when {
            error != null -> error
            line.invalidFilterId() || worker.invalidFilterId() -> "产线和人员 ID 应为正整数"
            else -> {
                apply(DebugQueryBody(
                    product = product.filterText(), process = process.filterText(), machine = machine.filterText(),
                    lineId = line.trim().toLongOrNull(), assigneeId = worker.trim().toLongOrNull(),
                    preparationStatus = preparation, dispatchedFrom = from.filterText(), dispatchedTo = to.filterText(),
                    createdFrom = createdFrom.filterText(), createdTo = createdTo.filterText()
                ))
                null
            }
        }
    }) {
        FilterChoice("准备结果", preparation, listOf("UNFINISHED", "COMPLETED").associateWith(Labels::preparationStatus)) {
            preparation = it
        }
        FormTextField(product, { product = it }, "产品型号")
        FormTextField(process, { process = it }, "工序名称")
        FormTextField(machine, { machine = it }, "机台编号或名称")
        val visibleLines = state.list.items.mapNotNull { it.lineId }.associateWith { "产线编号 $it" }
        IdFilter("产线", line, state.lines, visibleLines) { line = it }
        if (general) {
            val visiblePeople = state.list.items.mapNotNull { row ->
                row.currentAssigneeId?.let { it to (row.assigneeSnapshot.snapshotDisplayName() ?: "调试员编号 $it") }
            }.toMap()
            IdFilter("调试员", worker, state.people, visiblePeople) { worker = it }
            if (state.mineOnly && worker.isNotBlank()) Text("指定调试员后将关闭“只看我的”")
        }
        state.optionsError?.let { Text(it) }
        DateFilterFields("首次派单日期", from, to, { from = it }, { to = it })
        DateFilterFields("创建日期", createdFrom, createdTo, { createdFrom = it }, { createdTo = it })
    }
}
