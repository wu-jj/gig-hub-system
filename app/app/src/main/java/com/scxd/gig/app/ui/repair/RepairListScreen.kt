package com.scxd.gig.app.ui.repair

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.WorkerOrderListMode
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.Tone

private val STATUS_OPTIONS: List<Pair<String?, String>> = listOf(
    null to "全部",
    "WAIT_ACCEPT" to "待接单",
    "ACCEPTED" to "已接单",
    "WAIT_COORDINATION" to "待协调",
    "WAIT_HANDOVER" to "待交接",
    "REPAIRING" to "维修中",
    "PURCHASING" to "采购中",
    "WAIT_CONFIRM" to "待验收",
    "REWORKING" to "返工中",
    "SUCCESS" to "维修成功",
    "VOIDED" to "已作废"
)

@Composable
fun RepairListScreen(
    viewModel: RepairListViewModel,
    canCreate: Boolean,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onCreate: () -> Unit,
    title: String = "维修单",
    mode: WorkerOrderListMode = WorkerOrderListMode.GENERAL,
    bottomBar: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (mode == WorkerOrderListMode.INBOX && list.loaded) viewModel.refreshInbox() else viewModel.refresh()
    }

    Scaffold(
        topBar = {
            GigTopBar(title = title, onBack = onBack, onRefresh = viewModel::refresh)
        },
        floatingActionButton = {
            if (canCreate) {
                FloatingActionButton(onClick = onCreate) {
                    Icon(Icons.Default.Add, contentDescription = "新建报修")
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
                    placeholder = "单号、机台、故障",
                    modifier = Modifier.weight(1f)
                )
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

                list.isEmpty -> EmptyBlock("没有符合条件的维修单")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list.items, key = { it.repairNo.orEmpty() }) { order ->
                        val helper = state.mineOnly && viewModel.currentUserId != null &&
                            order.assigneeId != viewModel.currentUserId
                        val participation = when {
                            !helper -> null
                            mode == WorkerOrderListMode.INBOX -> "协作待接单"
                            mode == WorkerOrderListMode.ASSIGNED -> "协作中"
                            else -> "协作"
                        }
                        RepairOrderCard(order, participation) { order.repairNo?.let(onOpen) }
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
private fun RepairOrderCard(order: RepairOrderDto, participation: String?, onClick: () -> Unit) {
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
                    text = order.repairNo ?: "-",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (participation != null) {
                    StatusChip(text = participation, tone = StatusTone.of("ACCEPTED"))
                    Spacer(Modifier.width(6.dp))
                }
                if (order.urgency == "URGENT") {
                    StatusChip(text = "紧急", tone = Tone.DANGER)
                    Spacer(Modifier.width(6.dp))
                }
                StatusChip(
                    text = Labels.repairStatus(order.status),
                    tone = StatusTone.of(order.status)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${Labels.repairObjectType(order.objectType)} ${order.objectName ?: "-"}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = listOfNotNull(
                    order.machineCode?.takeIf { it.isNotBlank() },
                    order.objectCode?.takeIf { it.isNotBlank() }
                ).distinct().joinToString(" · ").ifBlank { "对象未指定" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!order.faultDescription.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = order.faultDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "主修 ${order.assigneeSnapshot.snapshotDisplayName() ?: "未指派"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = TimeUtil.displayShort(order.dispatchedAt ?: order.createdTime),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
