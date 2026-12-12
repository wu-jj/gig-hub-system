package com.scxd.gig.app.ui.inspection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.InspectionPoolBody
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.dateGroups
import com.scxd.gig.app.ui.debug.OrderFilters
import com.scxd.gig.app.ui.debug.OrderListHeading
import com.scxd.gig.app.ui.debug.OrderSummary
import com.scxd.gig.app.ui.debug.rememberOrderLocation

private val CLAIM_OPTIONS: List<Pair<String, String>> = listOf(
    InspectionPoolViewModel.CLAIM_ALL to "全部",
    InspectionPoolViewModel.CLAIM_UNCLAIMED to "未领取",
    InspectionPoolViewModel.CLAIM_MINE to "我领取的"
)

/**
 * 待检池。
 *
 * 领取只是把轮次挂到自己名下，判定必须回到调试单详情里做，
 * 所以这里只给"领取"和"进入判定"两个动作。
 */
@Composable
fun InspectionPoolScreen(
    viewModel: InspectionPoolViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    val me = viewModel.currentUserId
    val location = rememberOrderLocation()
    // 判定后返回待检池时重新查询，避免旧轮次仍可领取。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    var filtering by rememberSaveable { mutableStateOf(false) }
    var toggled by rememberSaveable(state.filters, state.claimState) { mutableStateOf(emptyList<String>()) }
    if (filtering) {
        InspectionPoolFilters(state.filters, { filtering = false }) {
            viewModel.applyFilters(it)
            filtering = false
        }
    }

    Scaffold(
        topBar = {
            GigTopBar(title = "待检池", onBack = onBack, onRefresh = viewModel::refresh) {
                TextButton(onClick = {
                    filtering = true
                }) { Text(if (state.filters == InspectionPoolBody()) "筛选" else "已筛选") }
            }
        },
        bottomBar = bottomBar
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            NoticeBanner("本车间公共待检池，同一轮仅首位领取人可提交判定。", Tone.INFO,
                Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            OrderFilters(CLAIM_OPTIONS, state.claimState) { it?.let(viewModel::onClaimStateChange) }
            val unclaimed = list.items.distinctBy { it.orderNo to it.roundNo }.count { it.claimedBy == null }
            val prefix = if (list.hasMore) "已加载中" else ""
            OrderListHeading("待检验池", "共 ${list.totalElements} 轮 · ${prefix}未领取 $unclaimed")

            if (list.error != null && list.items.isNotEmpty()) {
                NoticeBanner("刷新失败，以下为上次加载的待检轮次", Tone.WARNING, Modifier.padding(horizontal = 14.dp))
            }
            if (state.message != null) {
                NoticeBanner(
                    text = state.message!!,
                    tone = state.messageTone,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
                Spacer(Modifier.height(8.dp))
            }

            when {
                list.initialLoading -> LoadingBlock()
                list.error != null && list.items.isEmpty() ->
                    ErrorBlock(message = list.error!!, onRetry = viewModel::refresh)

                list.isEmpty -> EmptyBlock("当前筛选下没有待检轮次")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    dateGroups(
                        list, toggled, { toggled = it },
                        group = { it.dateGroup() },
                        key = { "${it.orderNo}-${it.roundNo}" }, unit = "轮"
                    ) { item ->
                        PoolCard(
                            item = item,
                            me = me,
                            workshop = location.workshopLabel(location.workshopId),
                            canClaim = viewModel.canClaim,
                            canOpen = viewModel.canOpen,
                            canInspect = viewModel.canInspect,
                            claiming = state.claimingOrderNo == item.orderNo,
                            busy = state.claimingOrderNo != null || list.loading,
                            onClaim = { viewModel.claim(item) },
                            onOpen = { item.orderNo?.let(onOpen) }
                        )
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
private fun PoolCard(
    item: InspectionPoolDto,
    me: Long?,
    workshop: String,
    canClaim: Boolean,
    canOpen: Boolean,
    canInspect: Boolean,
    claiming: Boolean,
    busy: Boolean,
    onClaim: () -> Unit,
    onOpen: () -> Unit
) {
    val claimedByMe = item.claimedBy != null && item.claimedBy == me

    val available = item.claimedBy == null && canClaim && item.roundNo != null && item.orderNo != null
    OrderSummary(
        title = item.productModel ?: "调试单",
        subtitle = "${item.processName ?: "未填工序"} · 第 ${item.roundNo ?: "—"} 轮",
        status = when {
            claimedByMe -> "我已领取"
            item.claimedBy == null -> "未领取"
            else -> "已领取"
        },
        tone = if (claimedByMe) Tone.SUCCESS else Tone.INFO,
        facts = listOf("车间" to workshop, "机台" to item.machineCode,
            "调试员" to item.assigneeSnapshot.snapshotDisplayName()),
        footer = "${item.orderNo.orEmpty()} · 送检 ${TimeUtil.displayShort(item.submittedAt)}",
        hint = when {
            claimedByMe -> "已由你领取，请核对本轮凭证"
            item.claimedBy != null -> "已由 ${item.claimedSnapshot.snapshotDisplayName() ?: "其他检验员"} 领取"
            else -> "进入本车间待检池"
        },
        action = when {
            claiming -> "领取中…"
            available -> "领取检验"
            !canOpen -> "无详情权限"
            claimedByMe && canInspect -> "去判定"
            else -> "查看"
        },
        onOpen = onOpen,
        enabled = canOpen && (!available || !busy),
        openEnabled = canOpen,
        onAction = if (available) onClaim else onOpen
    )
}
