package com.scxd.gig.app.ui.todo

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.TodoDto
import com.scxd.gig.app.data.repository.awaitingReceipt
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.Tone

private val STATUS_OPTIONS: List<Pair<String?, String>> = listOf(
    TodoListViewModel.STATUS_PENDING to "待处理",
    TodoListViewModel.STATUS_DONE to "已处理",
    TodoListViewModel.STATUS_INVALID to "已失效",
    null to "全部"
)

private val TYPE_OPTIONS: List<Pair<String?, String>> =
    listOf<Pair<String?, String>>(null to "全部类型") + Labels.TODO_TYPE.toList()

@Composable
fun TodoListScreen(
    viewModel: TodoListViewModel,
    onBack: () -> Unit,
    onOpen: (String?, String?) -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    Scaffold(
        topBar = {
            GigTopBar(title = "我的待办", onBack = onBack, onRefresh = viewModel::refresh)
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
                items(STATUS_OPTIONS) { option ->
                    FilterChip(
                        selected = state.status == option.first,
                        onClick = { viewModel.onStatusChange(option.first) },
                        label = { Text(option.second) }
                    )
                }
            }
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(TYPE_OPTIONS) { option ->
                    FilterChip(
                        selected = state.type == option.first,
                        onClick = { viewModel.onTypeChange(option.first) },
                        label = { Text(option.second) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            NoticeBanner(
                text = "查看消息或打开工单不会自动接单，请在工单详情中办理。",
                tone = Tone.NEUTRAL,
                modifier = Modifier.padding(horizontal = 14.dp)
            )
            Spacer(Modifier.height(8.dp))

            when {
                list.initialLoading -> LoadingBlock()
                list.error != null && list.items.isEmpty() ->
                    ErrorBlock(message = list.error!!, onRetry = viewModel::refresh)

                list.isEmpty -> EmptyBlock("没有符合条件的待办")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list.items, key = { it.todoNo.orEmpty() }) { todo ->
                        TodoCard(todo = todo, onClick = { onOpen(todo.bizType, todo.bizNo) })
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
private fun TodoCard(todo: TodoDto, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (todo.awaitingReceipt) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Labels.todoType(todo.type),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    text = if (todo.awaitingReceipt) "待接单" else Labels.todoStatus(todo.status),
                    tone = if (todo.awaitingReceipt) Tone.DANGER else StatusTone.of(todo.status)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${Labels.attachmentBizType(todo.bizType)} ${todo.bizNo ?: "-"}",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "生成 ${TimeUtil.display(todo.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (!todo.closedAt.isNullOrBlank()) {
                    Text(
                        text = "关闭 ${TimeUtil.displayShort(todo.closedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
