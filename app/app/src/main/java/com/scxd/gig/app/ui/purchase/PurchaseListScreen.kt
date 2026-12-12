package com.scxd.gig.app.ui.purchase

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
import com.scxd.gig.app.data.model.PurchaseOrderDto
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.ListDateGroup
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.dateGroups
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.debug.OrderFilters
import com.scxd.gig.app.ui.debug.OrderSummary
import com.scxd.gig.app.ui.debug.OrderListHeading

private val STATUS_OPTIONS: List<Pair<String?, String>> = listOf(
    null to "全部",
    "PENDING_APPROVAL" to "待审批",
    "APPROVED" to "已批准",
    "REJECTED" to "已驳回",
    "PROCURING" to "采购中",
    "ARRIVED" to "已到货",
    "RECEIVED" to "已领用"
)

/** 主管审批、采购跟进和通用列表共用卡片，状态标签按入口范围展示。 */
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
    val approvals = allowedStatuses == setOf("PENDING_APPROVAL")
    val follow = allowedStatuses == FOLLOW_STATUSES
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    var filtering by rememberSaveable { mutableStateOf(false) }
    var toggled by rememberSaveable(state.filters, state.status, state.mineOnly, state.latestOnly) { mutableStateOf(emptyList<String>()) }
    if (filtering) {
        PurchaseListFilters(state, { filtering = false }, viewModel::onKeywordChange) {
            viewModel.applyFilters(it)
            filtering = false
        }
    }

    Scaffold(
        topBar = {
            GigTopBar(title = if (approvals) "采购审批" else title, onBack = onBack, onRefresh = viewModel::refresh) {
                TextButton(onClick = {
                    filtering = true
                    viewModel.loadOptions()
                }) { Text(if (state.filters == PurchaseQueryBody() && state.keyword.isBlank()) "筛选" else "已筛选") }
            }
        },
        bottomBar = bottomBar
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            if (approvals || follow) {
                NoticeBanner(
                    if (approvals) "主任和维修主管都有审批权，首次有效决定立即生效。"
                    else "批准后登记采购与到货，拍照确认到货，维修员领用后恢复维修。",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            if (!approvals) {
                OrderFilters(STATUS_OPTIONS.filter { it.first == null || allowedStatuses == null || it.first in allowedStatuses },
                    state.status, viewModel::onStatusChange)
            }

            if (allowedStatuses == null) Row(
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
            OrderListHeading(title, if (list.loaded && list.error == null) "按申请日期 · ${list.totalElements} 单" else "按申请日期")

            when {
                list.initialLoading -> LoadingBlock()
                list.error != null && list.items.isEmpty() ->
                    ErrorBlock(message = list.error!!, onRetry = viewModel::refresh)

                list.isEmpty -> EmptyBlock(when {
                    approvals -> "暂无待审批采购\n维修员提交采购申请后会通知你。"
                    follow -> "暂无采购跟进\n审批通过后可在此登记采购与到货。"
                    else -> "没有符合条件的采购单"
                })
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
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

/** 摘要由服务端按“名称 规格 ×数量 单位”拼接。无法识别时直接展示摘要，不推断单位或补造数量。 */
internal fun purchaseSummary(order: PurchaseOrderDto): Pair<String, String?> {
    val first = order.itemSummary.orEmpty().substringBefore('；').trim()
    val quantity = first.substringAfterLast(" ×", "").trim().takeIf { it.firstOrNull()?.isDigit() == true }
    val title = (if (quantity == null) first else first.substringBeforeLast(" ×")).ifBlank { "采购申请" }
    return (if ((order.itemCount ?: 0) > 1) "$title 等 ${order.itemCount} 项" else title) to quantity
}

/** 列表与主任待办复用同一采购版本卡，点击后再按服务端权限读取明细。 */
@Composable
internal fun PurchaseOrderCard(order: PurchaseOrderDto, onClick: () -> Unit) {
    val (title, quantity) = purchaseSummary(order)
    val hint = when (order.status) {
        "PENDING_APPROVAL" -> "待审批 · 首次有效决定生效"
        "APPROVED" -> "待登记采购进度"
        "PROCURING" -> "采购中 · 到货后拍照登记"
        "ARRIVED" -> "等待维修员领用"
        "REJECTED" -> "已驳回 · 查看驳回原因"
        "RECEIVED" -> "已领用 · 查看记录"
        else -> "查看采购进度"
    }
    OrderSummary(
        title = title, subtitle = "关联 ${order.repairNo ?: "—"} · 采购组 ${order.groupNo ?: "—"}",
        status = Labels.purchaseStatus(order.status), tone = StatusTone.of(order.status),
        facts = listOf("数量" to quantity, "版本" to order.version?.let { "V$it" },
            "申请人" to order.requesterSnapshot.snapshotDisplayName()),
        footer = buildList {
            add("${order.purchaseNo ?: "—"} · 申请 ${TimeUtil.displayShort(order.submittedAt)}")
            order.approvalAt?.let { add("审批 ${order.approvalSnapshot.snapshotDisplayName() ?: "—"} · ${TimeUtil.display(it)}") }
            order.arrivedAt?.let { add("到货 ${TimeUtil.display(it)} · 领用 ${order.receivedAt?.let(TimeUtil::display) ?: "未领用"}") }
        }.joinToString("\n"),
        hint = hint, action = "查看采购", onOpen = onClick
    )
}
