package com.scxd.gig.app.ui.message

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.ui.common.rememberAppContainer
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.PickerField
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.DateFilterField

/** 本人消息与照片同步入口。未读总数取全局计数，缺少全局值时注明已加载范围。 */
@Composable
fun MessageListScreen(
    viewModel: MessageListViewModel,
    onBack: () -> Unit,
    onOpen: (String?, String?) -> Unit,
    bottomBar: @Composable () -> Unit = {},
    onPendingPhotos: (() -> Unit)? = null,
    pendingPhotos: Int = 0,
    unreadCount: Long? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val list = state.list
    val session = rememberAppContainer().sessionStore
    val canRead = session.user?.hasPermission(Perm.MESSAGE_READ) == true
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
            GigTopBar(title = "消息中心", onBack = onBack, onRefresh = viewModel::refresh)
        },
        bottomBar = bottomBar
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SectionCard(title = "消息与网络", trailing = {
                    Text(unreadCount?.let { "未读 $it" } ?: "已加载未读 ${state.unreadOnPage.size} 条",
                        style = MaterialTheme.typography.bodySmall)
                }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("只看未读", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.width(6.dp))
                        Switch(checked = state.unreadOnly, onCheckedChange = viewModel::onUnreadOnlyChange)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { showFilters = true }) {
                            Text(if (state.filters == MessageFilters()) "筛选" else "已筛选")
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        // 真机只开放当前账号的照片补传，消息已读不影响工单状态。
                        if (onPendingPhotos != null) {
                            TextButton(onClick = onPendingPhotos) { Text("待同步照片（$pendingPhotos）") }
                        }
                        if (canRead) TextButton(
                            onClick = viewModel::markPageRead,
                            enabled = !state.marking && state.unreadOnPage.isNotEmpty()
                        ) { Text("本页全部已读") }
                    }
                }
            }
            state.message?.let { item { NoticeBanner(text = it, tone = state.messageTone) } }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("消息中心", style = MaterialTheme.typography.titleSmall)
                    Text("按时间倒序", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when {
                list.initialLoading -> item { LoadingBlock() }
                list.error != null && list.items.isEmpty() ->
                    item { ErrorBlock(message = list.error, onRetry = viewModel::refresh) }
                list.isEmpty -> item {
                    EmptyBlock(when {
                        state.filters != MessageFilters() -> "没有符合筛选条件的消息"
                        state.unreadOnly -> "没有未读消息"
                        else -> "暂无消息\n派单、检验结果、到场确认与采购进度会通知到有权人员。"
                    })
                }
                else -> {
                    items(list.items.distinctBy { it.messageNo }, key = { it.messageNo.orEmpty() }) { message ->
                        MessageCard(message) {
                            message.readTarget(session.user)?.let { viewModel.markRead(listOf(it)) }
                            onOpen(message.bizType, message.bizNo)
                        }
                    }
                    item {
                        LoadMoreFooter(
                            hasMore = list.hasMore, loading = list.loadingMore, error = list.loadMoreError,
                            onLoadMore = viewModel::loadMore, onRetry = viewModel::loadMore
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
                DateFilterField("开始日期", from) { from = it; error = null }
                DateFilterField("结束日期", to) { to = it; error = null }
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

/** 消息缩写只辅助扫读，类型和关联单号仍完整保留。 */
internal fun messageIcon(title: String): String = when {
    "采购" in title -> "采"
    "确认" in title -> "确"
    "检" in title -> "检"
    else -> "单"
}

@Composable
private fun MessageCard(message: MessageDto, onClick: () -> Unit) {
    val title = message.title?.takeIf { it.isNotBlank() } ?: Labels.messageType(message.type)
    val unread = message.unread
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (unread) "未读" else "已读" },
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(1.dp, if (unread) Color(0xFFC6DBF8) else MaterialTheme.colorScheme.outlineVariant),
        color = if (unread) Color(0xFFF7FAFF) else MaterialTheme.colorScheme.surface
    ) {
        Row(Modifier.padding(horizontal = 11.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(30.dp).background(Color(0xFFE9F1FC), RoundedCornerShape(8.dp)), Alignment.Center) {
                Text(messageIcon(title), color = Color(0xFF12508F), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (unread) Spacer(Modifier.size(6.dp).background(Color(0xFF145DCA), CircleShape))
                    Text(title, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                }
                if (!message.summary.isNullOrBlank()) {
                    Text(message.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    listOfNotNull(Labels.messageType(message.type), message.bizType?.let(Labels::attachmentBizType),
                        message.bizNo, TimeUtil.display(message.createdAt)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
