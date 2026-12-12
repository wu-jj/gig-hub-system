package com.scxd.gig.app.ui.inspection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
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
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.ListDateGroup
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.dateGroups
import com.scxd.gig.app.ui.debug.OrderFilters
import com.scxd.gig.app.ui.debug.OrderListHeading
import com.scxd.gig.app.ui.debug.OrderSummary

private val HISTORY_FILTERS = listOf(null to "全部", "QUALIFIED" to "合格", "UNQUALIFIED" to "不合格")

/** 按检验轮展示本人的历史结论，点开原单可回看各轮照片和尺寸。 */
@Composable
fun InspectionHistoryScreen(
    viewModel: InspectionHistoryViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    var toggled by rememberSaveable(state.result) { mutableStateOf(emptyList<String>()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    Scaffold(
        topBar = { GigTopBar(title = "检验记录", onBack = onBack, onRefresh = viewModel::refresh) },
        bottomBar = bottomBar
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OrderFilters(HISTORY_FILTERS, state.result, viewModel::selectResult)
            OrderListHeading("我的检验记录", "按检验日期 · ${list.totalElements} 轮")
            when {
                !list.loaded || list.initialLoading -> LoadingBlock()
                list.error != null -> ErrorBlock(list.error, onRetry = viewModel::refresh)
                list.isEmpty -> EmptyBlock("暂无符合条件的检验记录，完成判定后可在这里查看")
                else -> LazyColumn(
                    Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 历史接口按本人判定轮次返回，不用检验时间伪造首次派单日期。
                    dateGroups(list, toggled, { toggled = it },
                        group = { ListDateGroup("检验", it.inspectedAt.take(10)) },
                        key = { "${it.orderNo}-${it.roundNo}" }, unit = "轮") { record ->
                        OrderSummary(
                            title = record.productModel ?: "调试单",
                            subtitle = "${record.processName ?: "未填工序"} · 机台 ${record.machineCode ?: "—"}",
                            status = Labels.inspectionResult(record.result),
                            tone = if (record.result == "QUALIFIED") Tone.SUCCESS else Tone.DANGER,
                            facts = listOf("机台" to record.machineCode, "轮次" to "第 ${record.roundNo} 轮",
                                "判定时间" to TimeUtil.displayShort(record.inspectedAt)),
                            footer = record.orderNo,
                            hint = "原结论只读保留",
                            action = "查看原单",
                            onOpen = { onOpen(record.orderNo) }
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
