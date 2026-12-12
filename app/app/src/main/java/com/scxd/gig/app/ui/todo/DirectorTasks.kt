package com.scxd.gig.app.ui.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.compose.material3.Scaffold
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.data.model.TodoQueryBody
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.data.repository.PurchaseRepository
import com.scxd.gig.app.data.repository.NotificationRepository
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.requestPage
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DirectorTaskGroup(val label: String, val bizType: String, val permission: Long) {
    PREPARATION("待准备 / 现场反馈", "DEBUG", Perm.DEBUG_QUERY),
    PURCHASE_APPROVAL("待审批采购", "PURCHASE", Perm.PURCHASE_QUERY),
    REPAIR_WORKFLOW("维修协调与验收", "REPAIR", Perm.TODO_QUERY)
}

data class DirectorTaskRow(val number: String, val description: String?, val date: String?, val todoNo: String? = null)

class DirectorTasksViewModel(
    user: UserVo,
    private val debugRepository: DebugRepository,
    private val purchaseRepository: PurchaseRepository,
    private val notificationRepository: NotificationRepository
) : ViewModel() {
    val groups = DirectorTaskGroup.entries.filter { user.hasPermission(it.permission) }
    private val _state = MutableStateFlow<Map<DirectorTaskGroup, PagedState<DirectorTaskRow>>>(emptyMap())
    val state = _state.asStateFlow()

    // 每类按业务状态独立分页，刷新时丢弃该类旧请求的结果。
    private val generation = mutableMapOf<DirectorTaskGroup, Int>()

    fun refresh() = groups.forEach { load(it, 1) }

    fun loadMore(group: DirectorTaskGroup) {
        val list = _state.value[group] ?: return
        if (list.hasMore && !list.loading && !list.loadingMore) load(group, list.page + 1)
    }

    private fun load(group: DirectorTaskGroup, page: Int) {
        val version = generation.getOrDefault(group, 0) + 1
        generation[group] = version
        val previous = _state.value[group] ?: PagedState()
        _state.update { it + (group to if (page == 1) previous.refreshing() else previous.loadingMore()) }
        viewModelScope.launch {
            val result = previous.requestPage(page, PAGE_SIZE, preservePages = true) { number, size ->
                query(group, number, size)
            }
            if (generation[group] != version) return@launch
            val next = result.fold(
                onSuccess = { previous.withPage(it, page) },
                onFailure = { previous.failed(it.message ?: "加载失败", page) }
            )
            _state.update { it + (group to next) }
        }
    }

    private suspend fun query(group: DirectorTaskGroup, page: Int, size: Int): Result<PageResult<DirectorTaskRow>> {
        return when (group) {
            DirectorTaskGroup.PREPARATION ->
                debugRepository.query(DebugQueryBody(status = "PENDING_PREP"), page, size).mapCatching { result ->
                    result.asTasks { row ->
                        DirectorTaskRow(requireNotNull(row.orderNo), row.machineName ?: row.machineCode, row.createdTime)
                    }
                }
            DirectorTaskGroup.PURCHASE_APPROVAL ->
                purchaseRepository.query(PurchaseQueryBody(status = "PENDING_APPROVAL", latestOnly = true), page, size)
                    .mapCatching { result ->
                        result.asTasks { row -> DirectorTaskRow(requireNotNull(row.purchaseNo), row.itemSummary, row.submittedAt) }
                    }
            DirectorTaskGroup.REPAIR_WORKFLOW ->
                notificationRepository.todos(TodoQueryBody(status = "PENDING", bizType = "REPAIR"), page, size)
                    .mapCatching { result ->
                        result.asTasks { row ->
                            DirectorTaskRow(
                                requireNotNull(row.bizNo), Labels.todoType(row.type), row.createdAt, row.todoNo
                            )
                        }
                    }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}

private fun <T> PageResult<T>.asTasks(transform: (T) -> DirectorTaskRow): PageResult<DirectorTaskRow> =
    PageResult(content.map(transform), totalElements, totalPages, number, size, first, last, numberOfElements, empty)

@Composable
fun DirectorTasksScreen(
    viewModel: DirectorTasksViewModel,
    onOpen: (String, String) -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    Scaffold(
        topBar = { GigTopBar(title = "待办审批", onRefresh = viewModel::refresh) },
        bottomBar = bottomBar
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            viewModel.groups.forEach { group ->
                val groupState = state[group]
                item(key = group.name) {
                    val count = groupState?.takeIf { it.loaded && it.error == null }?.totalElements
                    Text(listOfNotNull(group.label, count?.let { "$it 项" }).joinToString(" · "),
                        style = MaterialTheme.typography.titleMedium)
                }
                when {
                    groupState == null || groupState.initialLoading -> item { LoadingBlock() }
                    groupState.error != null -> item { ErrorBlock(groupState.error, onRetry = viewModel::refresh) }
                    groupState.isEmpty -> item { EmptyBlock("暂无${group.label}工单") }
                    else -> {
                        val dates = groupState.items.distinctBy { it.todoNo ?: it.number }
                            .groupBy { TimeUtil.displayDate(it.date, "日期未记录") }
                        dates.forEach { (date, rows) ->
                            item(key = "${group.name}-date-$date") {
                                Text(date, style = MaterialTheme.typography.labelMedium)
                            }
                            items(rows, key = { "${group.name}-${it.todoNo ?: it.number}" }) { row ->
                                TaskRow(
                                    title = row.number,
                                    description = row.description.orEmpty(),
                                    onClick = { onOpen(group.bizType, row.number) }
                                )
                            }
                        }
                        item {
                            LoadMoreFooter(
                                hasMore = groupState.hasMore,
                                loading = groupState.loadingMore,
                                error = groupState.loadMoreError,
                                onLoadMore = { viewModel.loadMore(group) },
                                onRetry = { viewModel.loadMore(group) }
                            )
                        }
                    }
                }
            }
        }
    }
}
