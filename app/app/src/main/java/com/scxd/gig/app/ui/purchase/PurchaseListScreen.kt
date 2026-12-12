package com.scxd.gig.app.ui.purchase

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.PurchaseOrderDto
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.ListDateGroup
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.dateGroups

private val STATUS_OPTIONS: List<Pair<String?, String>> = listOf(
    null to "全部",
    "PENDING_APPROVAL" to "待审批",
    "APPROVED" to "已批准",
    "REJECTED" to "已驳回",
    "PROCURING" to "采购中",
    "ARRIVED" to "已到货",
    "RECEIVED" to "已领用"
)

@Composable
fun PurchaseListScreen(
    viewModel: PurchaseListViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    title: String = "采购",
    allowedStatuses: Set<String>? = null,
    bottomBar: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    var filtering by rememberSaveable { mutableStateOf(false) }
    var toggled by rememberSaveable(state.filters, state.status) { mutableStateOf(emptyList<String>()) }
    if (filtering) {
        PurchaseListFilters(state, { filtering = false }) {
            viewModel.applyFilters(it)
            filtering = false
        }
    }

    Scaffold(
        topBar = {
            GigTopBar(title = title, onBack = onBack, onRefresh = viewModel::refresh) {
                TextButton(onClick = {
                    filtering = true
                    viewModel.loadOptions()
                }) { Text(if (state.filters == PurchaseQueryBody()) "筛选" else "已筛选") }
            }
        },
        bottomBar = bottomBar
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(STATUS_OPTIONS.filter { allowedStatuses == null || it.first in allowedStatuses }) { option ->
                    FilterChip(
                        selected = state.status == option.first,
                        onClick = { viewModel.onStatusChange(option.first) },
                        label = { Text(option.second) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormTextField(
                    value = state.keyword,
                    onValueChange = viewModel::onKeywordChange,
                    label = "关键字",
                    placeholder = "采购号、组号、维修单号",
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = viewModel::refresh) { Text("查询") }
            }
            if (allowedStatuses == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "只看最新版本",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = state.latestOnly,
                        onCheckedChange = viewModel::onLatestOnlyChange
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = "只看我申请的",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = state.mineOnly,
                        onCheckedChange = viewModel::onMineOnlyChange
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            when {
                list.initialLoading -> LoadingBlock()
                list.error != null && list.items.isEmpty() ->
                    ErrorBlock(message = list.error!!, onRetry = viewModel::refresh)

                list.isEmpty -> EmptyBlock("没有符合条件的采购单")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    dateGroups(
                        list, toggled, { toggled = it },
                        group = { ListDateGroup("申请日期", it.groupDate ?: it.submittedAt?.take(10)) },
                        key = { it.purchaseNo.orEmpty() }
                    ) { order ->
                        PurchaseOrderCard(order = order, onClick = { order.purchaseNo?.let(onOpen) })
                    }
                    item {
                        LoadMoreFooter(
                            hasMore = list.hasMore,
                            loading = list.loadingMore,
                            error = list.loadMoreError,
                            onLoadMore = viewModel::loadMore,
                            onRetry = viewModel::loadMore
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PurchaseOrderCard(order: PurchaseOrderDto, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = order.purchaseNo ?: "-",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    text = Labels.purchaseStatus(order.status),
                    tone = StatusTone.of(order.status)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "采购组 ${order.groupNo ?: "-"} · 第 ${order.version ?: "-"} 版",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "维修单 ${order.repairNo ?: "-"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            order.approvalAt?.let {
                Text("审批 ${order.approvalSnapshot.snapshotDisplayName() ?: "-"} · ${TimeUtil.display(it)}",
                    style = MaterialTheme.typography.bodySmall)
            }
            order.arrivedAt?.let {
                Text("到货 ${TimeUtil.display(it)} · 领用 ${order.receivedAt?.let(TimeUtil::display) ?: "未领用"}",
                    style = MaterialTheme.typography.bodySmall)
            }
            if (!order.itemSummary.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = order.itemSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "申请人 ${order.requesterSnapshot.snapshotDisplayName() ?: "-"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = TimeUtil.displayShort(order.submittedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
