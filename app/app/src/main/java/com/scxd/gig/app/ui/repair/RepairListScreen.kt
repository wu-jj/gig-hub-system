package com.scxd.gig.app.ui.repair

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.ListDateGroup
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.WorkerOrderListMode
import com.scxd.gig.app.ui.common.dateGroups
import com.scxd.gig.app.ui.debug.OrderFilters
import com.scxd.gig.app.ui.debug.OrderListHeading
import com.scxd.gig.app.ui.debug.OrderSummary
import com.scxd.gig.app.ui.debug.rememberOrderLocation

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
    val location = rememberOrderLocation()
    var searching by rememberSaveable { mutableStateOf(mode == WorkerOrderListMode.GENERAL) }
    var toggled by rememberSaveable(state.status, state.keyword) { mutableStateOf(emptyList<String>()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (mode == WorkerOrderListMode.INBOX && list.loaded) viewModel.refreshInbox() else viewModel.refresh()
    }

    Scaffold(
        topBar = {
            GigTopBar(title = title, onBack = onBack, onRefresh = viewModel::refresh) {
                if (mode != WorkerOrderListMode.GENERAL) {
                    TextButton(onClick = { searching = !searching }) {
                        Text(if (searching) "收起" else if (state.keyword.isBlank()) "搜索" else "已搜索")
                    }
                }
            }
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
            if (mode == WorkerOrderListMode.INBOX) {
                NoticeBanner("接单后手动开工，拍到岗照开始计时。完工后拍照，再通知主任验收。", Tone.INFO,
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            } else {
                OrderFilters(STATUS_OPTIONS.filter { mode.allowsStatus(it.first) }, state.status, viewModel::onStatusChange)
            }

            if (searching) Row(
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
            OrderListHeading(title, "按报修日期 · ${list.totalElements} 单")
            if (list.error != null && list.items.isNotEmpty()) {
                NoticeBanner("刷新失败，以下为上次加载的工单", Tone.WARNING, Modifier.padding(horizontal = 14.dp))
            }
            when {
                list.initialLoading -> LoadingBlock()
                list.error != null && list.items.isEmpty() ->
                    ErrorBlock(message = list.error!!, onRetry = viewModel::refresh)

                list.isEmpty -> EmptyBlock(when (mode) {
                    WorkerOrderListMode.INBOX -> "暂无待接维修单，主任派单后会显示在这里"
                    WorkerOrderListMode.ASSIGNED -> "暂无符合条件的维修记录"
                    else -> "没有符合条件的维修单"
                })
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    dateGroups(list, toggled, { toggled = it }, group = { it.repairDateGroup() },
                        key = { it.repairNo.orEmpty() }) { order ->
                        val helper = state.mineOnly && viewModel.currentUserId != null &&
                            order.assigneeId != viewModel.currentUserId
                        val participation = when {
                            !helper -> null
                            mode == WorkerOrderListMode.INBOX -> "协作待接单"
                            mode == WorkerOrderListMode.ASSIGNED -> "协作中"
                            else -> "协作"
                        }
                        RepairOrderCard(order, participation, location.workshopLabel(order.workshopId), mode) { order.repairNo?.let(onOpen) }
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

/** 以报修派工日归组；创建时间不足以推断实际派工日期。 */
internal fun RepairOrderDto.repairDateGroup() = ListDateGroup("报修", groupDate ?: dispatchedAt?.take(10))

@Composable
private fun RepairOrderCard(
    order: RepairOrderDto, participation: String?, workshop: String, mode: WorkerOrderListMode, onClick: () -> Unit
) {
    val status = order.status
    val hint = when {
        participation != null -> participation
        status == "WAIT_ACCEPT" -> "接单后手动开工，再拍到岗照"
        status == "ACCEPTED" -> "已接单，等待手动开工"
        status == "WAIT_HANDOVER" -> "待交接 · 查看交接安排"
        status == "WAIT_COORDINATION" -> "待协调 · 查看处理进展"
        status == "REPAIRING" -> "到岗、采购与完工拍照"
        status == "PURCHASING" -> "待料中，采购到货后领用"
        status == "WAIT_CONFIRM" -> "等待主任到场验收"
        status == "REWORKING" -> "新一轮到岗、完工与验收"
        status == "SUCCESS" -> "维修成功 · 查看历轮记录"
        status == "VOIDED" -> "已作废 · 保留原始记录"
        else -> "查看工单进度"
    }
    val action = when {
        mode == WorkerOrderListMode.INBOX -> if (participation != null) "去协作" else "去接单"
        mode == WorkerOrderListMode.GENERAL || participation != null -> "查看"
        status == "PURCHASING" -> "跟进采购"
        status in setOf("ACCEPTED", "REPAIRING", "REWORKING") -> "去处理"
        else -> "查看"
    }
    val fixture = order.objectType == "FIXTURE"
    val title = if (fixture) order.objectCode ?: order.objectName else order.machineCode ?: order.objectName
    OrderSummary(
        title ?: "维修单",
        listOfNotNull(order.faultType, Labels.repairObjectType(order.objectType), order.faultDescription).joinToString(" · "),
        Labels.repairStatus(status), StatusTone.of(status),
        listOf("车间" to workshop, (if (fixture) "工位" else "机台") to order.machineCode,
            "主修" to order.assigneeSnapshot.snapshotDisplayName()),
        listOfNotNull(order.repairNo, "报修 ${TimeUtil.displayShort(order.dispatchedAt)}", participation).joinToString(" · "),
        hint, action, onClick, urgent = order.urgency == "URGENT"
    )
}
