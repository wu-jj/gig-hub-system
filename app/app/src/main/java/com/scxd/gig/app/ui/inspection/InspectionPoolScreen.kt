package com.scxd.gig.app.ui.inspection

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone

private val CLAIM_OPTIONS: List<Pair<String, String>> = listOf(
    InspectionPoolViewModel.CLAIM_UNCLAIMED to "可领取",
    InspectionPoolViewModel.CLAIM_MINE to "我已领取",
    InspectionPoolViewModel.CLAIM_ALL to "全部"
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
    onOpen: (String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    val me = viewModel.currentUserId

    Scaffold(
        topBar = { GigTopBar(title = "待检池", onBack = onBack, onRefresh = viewModel::refresh) }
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
                items(CLAIM_OPTIONS) { option ->
                    FilterChip(
                        selected = state.claimState == option.first,
                        onClick = { viewModel.onClaimStateChange(option.first) },
                        label = { Text(option.second) }
                    )
                }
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
                    items(list.items, key = { "${it.orderNo}-${it.roundNo}" }) { item ->
                        PoolCard(
                            item = item,
                            me = me,
                            claiming = state.claimingOrderNo == item.orderNo,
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
    claiming: Boolean,
    onClaim: () -> Unit,
    onOpen: () -> Unit
) {
    val claimedByMe = item.claimedBy != null && item.claimedBy == me

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.orderNo ?: "-",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    text = Labels.debugStatus(item.orderStatus),
                    tone = StatusTone.of(item.orderStatus)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = listOfNotNull(
                    item.machineCode?.takeIf { it.isNotBlank() },
                    item.machineName?.takeIf { it.isNotBlank() }
                ).joinToString(" ").ifBlank { "机台未指定" },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "产品 ${item.productModel ?: "-"} · 工序 ${item.processName ?: "-"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "第 ${item.roundNo ?: "-"} 轮 · 送检 ${TimeUtil.display(item.submittedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when {
                        item.claimedBy == null -> "尚未领取"
                        claimedByMe -> "我已领取"
                        else -> "已由 ${item.claimedSnapshot ?: "他人"} 领取"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                when {
                    claimedByMe -> Button(onClick = onOpen) { Text("进入判定") }
                    item.claimedBy == null -> Button(
                        onClick = onClaim,
                        enabled = !claiming
                    ) { Text(if (claiming) "领取中…" else "领取") }

                    else -> Unit
                }
            }
        }
    }
}
