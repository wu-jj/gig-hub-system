package com.scxd.gig.app.ui.inspection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.todo.TaskRow

private val HISTORY_FILTERS = listOf(null to "全部", "QUALIFIED" to "合格", "UNQUALIFIED" to "不合格")

@Composable
fun InspectionHistoryScreen(
    viewModel: InspectionHistoryViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    Scaffold(
        topBar = { GigTopBar(title = "检验记录", onBack = onBack, onRefresh = viewModel::refresh) },
        bottomBar = bottomBar
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HISTORY_FILTERS.forEach { (value, label) ->
                        FilterChip(
                            selected = state.result == value,
                            onClick = { viewModel.selectResult(value) },
                            label = { Text(label) }
                        )
                    }
                }
            }
            when {
                !list.loaded || list.initialLoading -> item { LoadingBlock() }
                list.error != null -> item { ErrorBlock(list.error, onRetry = viewModel::refresh) }
                list.isEmpty -> item { EmptyBlock("暂无符合条件的检验记录") }
                else -> {
                    items(list.items.distinctBy { it.orderNo to it.roundNo }, key = { "${it.orderNo}-${it.roundNo}" }) {
                        TaskRow(
                            title = "${it.orderNo} · 第 ${it.roundNo} 轮",
                            description = listOfNotNull(
                                Labels.inspectionResult(it.result), it.machineCode, it.productModel, it.processName,
                                TimeUtil.displayShort(it.inspectedAt)
                            ).joinToString(" · "),
                            onClick = { onOpen(it.orderNo) }
                        )
                    }
                    item {
                        LoadMoreFooter(list.hasMore, list.loadingMore, list.loadMoreError,
                            onLoadMore = viewModel::loadMore, onRetry = viewModel::loadMore)
                    }
                }
            }
        }
    }
}
