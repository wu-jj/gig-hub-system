package com.scxd.gig.app.ui.message

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.PickerField
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.Tone

@Composable
fun MessageListScreen(
    viewModel: MessageListViewModel,
    onBack: () -> Unit,
    onOpen: (String?, String?) -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    var showFilters by rememberSaveable { mutableStateOf(false) }

    if (showFilters) {
        MessageFilterDialog(
            filters = state.filters,
            onApply = {
                viewModel.onFiltersChange(it)
                showFilters = false
            },
            onDismiss = { showFilters = false }
        )
    }

    Scaffold(
        topBar = {
            GigTopBar(title = "站内消息", onBack = onBack, onRefresh = viewModel::refresh)
        },
        bottomBar = bottomBar
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "只看未读",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                Switch(
                    checked = state.unreadOnly,
                    onCheckedChange = viewModel::onUnreadOnlyChange
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showFilters = true }) {
                    Text(if (state.filters == MessageFilters()) "筛选" else "已筛选")
                }
                TextButton(
                    onClick = viewModel::markPageRead,
                    enabled = !state.marking && state.unreadOnPage.isNotEmpty()
                ) { Text("本页全部已读") }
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

                list.isEmpty -> EmptyBlock(
                    when {
                        state.filters != MessageFilters() -> "没有符合筛选条件的消息"
                        state.unreadOnly -> "没有未读消息"
                        else -> "没有消息"
                    }
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list.items, key = { it.messageNo.orEmpty() }) { message ->
                        MessageCard(
                            message = message,
                            onClick = {
                                if (message.unread) {
                                    message.messageNo?.let { viewModel.markRead(listOf(it)) }
                                }
                                onOpen(message.bizType, message.bizNo)
                            }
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
private fun MessageFilterDialog(
    filters: MessageFilters,
    onApply: (MessageFilters) -> Unit,
    onDismiss: () -> Unit
) {
    var type by rememberSaveable { mutableStateOf(filters.type) }
    var from by rememberSaveable { mutableStateOf(filters.from?.toString().orEmpty()) }
    var to by rememberSaveable { mutableStateOf(filters.to?.toString().orEmpty()) }
    var showTypes by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("筛选消息") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box {
                    PickerField(
                        label = "消息类型",
                        value = type?.let(Labels::messageType),
                        placeholder = "全部类型",
                        onClick = { showTypes = true }
                    )
                    DropdownMenu(expanded = showTypes, onDismissRequest = { showTypes = false }) {
                        DropdownMenuItem(
                            text = { Text("全部类型") },
                            onClick = {
                                type = null
                                showTypes = false
                            }
                        )
                        Labels.MESSAGE_TYPE.forEach { (code, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    type = code
                                    showTypes = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = from,
                    onValueChange = {
                        from = it
                        error = null
                    },
                    label = { Text("开始日期") },
                    placeholder = { Text("YYYY-MM-DD") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = to,
                    onValueChange = {
                        to = it
                        error = null
                    },
                    label = { Text("结束日期") },
                    placeholder = { Text("YYYY-MM-DD") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                MessageFilters.parse(type, from, to).fold(
                    onSuccess = onApply,
                    onFailure = { error = it.message }
                )
            }) { Text("应用") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onApply(MessageFilters()) }) { Text("清除筛选") }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}

@Composable
private fun MessageCard(message: MessageDto, onClick: () -> Unit) {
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
                    text = message.title ?: Labels.messageType(message.type),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (message.unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (message.unread) {
                    StatusChip(text = "未读", tone = Tone.WARNING)
                    Spacer(Modifier.width(6.dp))
                }
                StatusChip(text = Labels.messageType(message.type), tone = Tone.NEUTRAL)
            }
            if (!message.summary.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = message.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${Labels.attachmentBizType(message.bizType)} ${message.bizNo ?: "-"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = TimeUtil.displayShort(message.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
