package com.scxd.gig.app.ui.debug

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.WorkerOrderListMode
import com.scxd.gig.app.ui.common.dateGroups

private val STATUS_OPTIONS: List<Pair<String?, String>> = listOf(
    null to "全部",
    "PENDING_PREP" to "待准备",
    "WAIT_ACCEPT" to "待接单",
    "DEBUGGING" to "调试中",
    "WAIT_INSPECT" to "待检验",
    "REWORKING" to "返工中",
    "QUALIFIED" to "合格完成",
    "VOIDED" to "已作废"
)

@Composable
fun DebugListScreen(
    viewModel: DebugListViewModel,
    canCreate: Boolean,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onCreate: () -> Unit,
    title: String = "调试单",
    mode: WorkerOrderListMode = WorkerOrderListMode.GENERAL,
    bottomBar: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (mode == WorkerOrderListMode.INBOX && list.loaded) viewModel.refreshInbox() else viewModel.refresh()
    }

    var filtering by rememberSaveable { mutableStateOf(false) }
    var toggled by rememberSaveable(state.filters, state.status) { mutableStateOf(emptyList<String>()) }
    if (filtering) {
        DebugListFilters(state, mode == WorkerOrderListMode.GENERAL, { filtering = false }) {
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
                }) { Text(if (state.filters == DebugQueryBody()) "筛选" else "已筛选") }
            }
        },
        floatingActionButton = {
            if (canCreate) {
                FloatingActionButton(onClick = onCreate) {
                    Icon(Icons.Default.Add, contentDescription = "新建调试单")
                }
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
                items(STATUS_OPTIONS.filter { mode.allowsStatus(it.first) }) { option ->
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
                    placeholder = "单号、机台编号",
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = viewModel::refresh) { Text("查询") }
                if (mode == WorkerOrderListMode.GENERAL) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "只看我的",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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

                list.isEmpty -> EmptyBlock("没有符合条件的调试单")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        bottom = 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    dateGroups(
                        list, toggled, { toggled = it },
                        group = { it.dateGroup() },
                        key = { it.orderNo.orEmpty() }
                    ) { order ->
                        DebugOrderCard(order = order, onClick = { order.orderNo?.let(onOpen) })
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
private fun DebugOrderCard(order: DebugOrderDto, onClick: () -> Unit) {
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
                    text = order.orderNo ?: "-",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    text = Labels.debugStatus(order.status),
                    tone = StatusTone.of(order.status)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = listOfNotNull(
                    order.machineCode?.takeIf { it.isNotBlank() },
                    order.machineName?.takeIf { it.isNotBlank() }
                ).joinToString(" ").ifBlank { "机台未指定" },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "产品 ${order.productModel ?: "-"} · 工序 ${order.processName ?: "-"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "处理人 ${order.assigneeSnapshot.snapshotDisplayName() ?: "未指派"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = TimeUtil.displayShort(order.latestDispatchedAt ?: order.createdTime),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "准备 ${Labels.preparationStatus(order.preparationStatus)} · 第 ${order.currentRoundNo ?: "-"} 轮 · 第 ${order.currentDispatchNo ?: "-"} 派",
                style = MaterialTheme.typography.bodySmall
            )
            val rework = order.reworkCount ?: 0
            val correction = order.correctionCount ?: 0
            if (rework > 0 || correction > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "返工 $rework 次 · 纠错 $correction 次",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
