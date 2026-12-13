package com.scxd.gig.app.ui.purchase

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.ui.common.DateFilterFields
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.IdFilter
import com.scxd.gig.app.ui.common.ListFilterDialog
import com.scxd.gig.app.ui.common.dateRangeError
import com.scxd.gig.app.ui.common.filterText
import com.scxd.gig.app.ui.common.invalidFilterId

/** 组装本次查询，选择本人时仅使用当前会话的人员编号。 */
internal fun PurchaseListViewModel.UiState.query(me: Long?) = filters.copy(
    status = status, latestOnly = latestOnly, keyword = keyword.filterText(),
    requesterId = if (mineOnly) me else filters.requesterId
)

/** 主管页将关键字收进筛选框，通用列表同时保留快捷查询。 */
@Composable
internal fun PurchaseListFilters(
    state: PurchaseListViewModel.UiState, onClose: () -> Unit, onKeywordChange: (String) -> Unit, apply: (PurchaseQueryBody) -> Unit
) {
    val filters = state.filters
    var keyword by rememberSaveable { mutableStateOf(state.keyword) }
    var repair by rememberSaveable { mutableStateOf(filters.repairNo.orEmpty()) }
    var group by rememberSaveable { mutableStateOf(filters.groupNo.orEmpty()) }
    var item by rememberSaveable { mutableStateOf(filters.itemKeyword.orEmpty()) }
    var worker by rememberSaveable { mutableStateOf(filters.requesterId?.toString().orEmpty()) }
    var from by rememberSaveable { mutableStateOf(filters.submittedFrom) }
    var to by rememberSaveable { mutableStateOf(filters.submittedTo) }
    ListFilterDialog(onClose, { onKeywordChange(""); apply(PurchaseQueryBody()) }, onApply = {
        val error = dateRangeError("申请日期", from, to)
        when {
            error != null -> error
            worker.invalidFilterId() -> "申请人 ID 应为正整数"
            else -> {
                onKeywordChange(keyword)
                apply(PurchaseQueryBody(
                    repairNo = repair.filterText(), groupNo = group.filterText(), requesterId = worker.trim().toLongOrNull(),
                    itemKeyword = item.filterText(), submittedFrom = from.filterText(), submittedTo = to.filterText()
                ))
                null
            }
        }
    }) {
        FormTextField(keyword, { keyword = it }, "关键字", placeholder = "采购号、组号、维修单号")
        FormTextField(repair, { repair = it }, "维修单号")
        FormTextField(group, { group = it }, "采购组号")
        FormTextField(item, { item = it }, "物品名称或规格")
        val visiblePeople = state.list.items.mapNotNull { row ->
            row.requesterId?.let { it to (row.requesterSnapshot.snapshotDisplayName() ?: "申请人编号 $it") }
        }.toMap()
        IdFilter("申请人", worker, state.people, visiblePeople) { worker = it }
        if (state.mineOnly && worker.isNotBlank()) Text("指定申请人后将关闭“只看我申请的”")
        state.optionsError?.let { Text(it) }
        DateFilterFields("申请日期", from, to, { from = it }, { to = it })
    }
}
