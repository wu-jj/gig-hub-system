package com.scxd.gig.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.model.WorkbenchDateGroupDto
import com.scxd.gig.app.data.model.WorkbenchOrderDto
import com.scxd.gig.app.ui.common.ChoiceDialog
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.ErrorBlock
import com.scxd.gig.app.ui.common.LoadMoreFooter
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.PickerField
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.navigation.Routes
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HeaderBlue = Color(0xFF142F4D)
private val HeaderMuted = Color(0xFFCDDAE8)
private val Weekday = DateTimeFormatter.ofPattern("EEE", Locale.SIMPLIFIED_CHINESE)

private data class WorkbenchChoice(val label: String, val route: String)
private data class WorkbenchStatusChoice(val label: String, val value: WorkbenchStatus?)

@Composable
fun WorkbenchScreen(
    receiptCount: Long,
    user: UserVo,
    viewModel: WorkbenchViewModel,
    homeViewModel: HomeViewModel,
    onNavigate: (String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val home by homeViewModel.state.collectAsStateWithLifecycle()
    var chooseOrderType by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var chooseStatus by rememberSaveable { mutableStateOf(false) }

    val createChoices = buildList {
        if (user.hasPermission(Perm.DEBUG_CREATE)) add(WorkbenchChoice("调试单", Routes.DEBUG_CREATE))
        if (user.hasPermission(Perm.REPAIR_CREATE)) add(WorkbenchChoice("维修单", Routes.REPAIR_CREATE))
    }
    val summary = state.summary

    fun refresh() {
        viewModel.refresh()
        homeViewModel.refresh()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }

    Scaffold(
        topBar = {
            WorkbenchHeader(
                user = user,
                factoryName = state.factoryName,
                workshopName = state.workshopName,
                unreadMessages = home.unreadMessages,
                onRefresh = ::refresh,
                onNavigate = onNavigate
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column {
                    if (createChoices.isNotEmpty()) {
                        HorizontalDivider()
                        Button(
                            onClick = { chooseOrderType = true },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Text("新建派单", modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                    WorkbenchBottomNavigation(
                        user = user,
                        selected = Routes.HOME,
                        onNavigate = onNavigate,
                        pendingTodos = state.prepCount + home.directorReviewTodos,
                        activeOrders = state.activeCount,
                        unreadMessages = home.unreadMessages
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (receiptCount > 0) item { PendingReceipts(receiptCount, onNavigate) }
            item {
                WorkbenchMetrics(
                    waitAccept = state.waitAcceptCount,
                    waitInspect = state.waitInspectCount,
                    pendingTodos = state.prepCount + home.directorReviewTodos,
                    onWaitAccept = { viewModel.filterAllByStatus(WorkbenchStatus.WAIT_ACCEPT) },
                    onWaitInspect = { viewModel.filterAllByStatus(WorkbenchStatus.WAIT_INSPECT) },
                    onTodos = { onNavigate(Routes.DIRECTOR_TODOS) }
                )
            }

            item {
                WorkbenchTypeSelector(selected = state.type, onSelect = viewModel::selectType)
            }
            item {
                PickerField(
                    label = "状态筛选",
                    value = state.status?.label ?: "全部状态",
                    onClick = { chooseStatus = true }
                )
            }

            item {
                PickerField(
                    label = "组合筛选",
                    value = state.filters.query(includeDateRange = true).size.takeIf { it > 0 }
                        ?.let { "已应用 $it 项" } ?: "日期、机台、人员、产品、工序、准备、故障类型和单号",
                    onClick = { viewModel.loadPeople(); showFilters = true }
                )
            }

            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("本车间工单", style = MaterialTheme.typography.titleSmall)
                    summary?.let {
                        Text(
                            "按日期 · ${it.total} 单",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val error = state.groupsError
            when {
                state.groupsLoading && summary == null -> item { LoadingBlock() }
                error != null -> item { ErrorBlock(message = error, onRetry = viewModel::refresh) }
                summary?.groups.isNullOrEmpty() -> item { EmptyBlock("当前筛选下没有工单") }
                else -> summary?.groups.orEmpty().forEach { group ->
                    val expanded = state.isExpanded(group.date)
                    item(key = "date-${group.date}") {
                        WorkbenchDateHeader(group, expanded, group.date == state.today) {
                            viewModel.toggleDate(group.date)
                        }
                    }

                    if (expanded) {
                        val page = state.datePages[group.date]
                        items(page?.items.orEmpty(), key = { "${it.type}-${it.orderNo}" }) { order ->
                            WorkbenchOrderCard(order = order, onOpen = {
                                when (order.type) {
                                    "DEBUG" -> onNavigate(Routes.debugDetail(order.orderNo))
                                    "REPAIR" -> onNavigate(Routes.repairDetail(order.orderNo))
                                }
                            })
                        }
                        if (state.groupsLoading || page?.loading == true || page?.error != null || page?.cursor != null) {
                            item(key = "page-${group.date}") {
                                when {
                                    state.groupsLoading || (page?.loading == true && page.items.isEmpty()) -> LoadingBlock()
                                    page?.error != null && page.items.isEmpty() ->
                                        ErrorBlock(message = page.error, onRetry = { viewModel.loadDate(group.date) })
                                    else -> LoadMoreFooter(
                                        hasMore = page?.cursor != null,
                                        loading = page?.loading == true,
                                        error = page?.error,
                                        onLoadMore = { viewModel.loadDate(group.date) },
                                        onRetry = { viewModel.loadDate(group.date) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            home.error?.let { errorMessage ->
                item { NoticeBanner(text = errorMessage, tone = Tone.WARNING) }
            }
        }
    }

    if (showFilters) {
        WorkbenchFiltersDialog(state.filters, state.people, state.peopleError, onApply = {
            viewModel.setFilters(it)
            showFilters = false
        }, onClose = { showFilters = false })
    }

    if (chooseOrderType) {
        ChoiceDialog(
            title = "选择工单类型",
            options = createChoices,
            label = { it.label },
            onSelect = {
                chooseOrderType = false
                onNavigate(it.route)
            },
            onDismiss = { chooseOrderType = false }
        )
    }

    if (chooseStatus) {
        val options = listOf(WorkbenchStatusChoice("全部状态", null)) +
            WorkbenchStatus.entries.filter(state.type::supports).map { WorkbenchStatusChoice(it.label, it) }
        ChoiceDialog(
            title = "状态筛选",
            options = options,
            selected = options.firstOrNull { it.value == state.status },
            label = { it.label },
            onSelect = {
                chooseStatus = false
                viewModel.selectStatus(it.value)
            },
            onDismiss = { chooseStatus = false }
        )
    }
}

@Composable
private fun WorkbenchHeader(
    user: UserVo,
    factoryName: String?,
    workshopName: String?,
    unreadMessages: Long,
    onRefresh: () -> Unit,
    onNavigate: (String) -> Unit
) {
    var showActions by remember { mutableStateOf(false) }
    val organization = listOfNotNull(factoryName, workshopName).joinToString(" · ")

    Surface(color = HeaderBlue, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = organization.ifBlank { "车间主任" },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = HeaderMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (user.hasPermission(Perm.MESSAGE_QUERY)) {
                    HeaderButton(
                        label = "消息",
                        count = unreadMessages,
                        onClick = { onNavigate(Routes.MESSAGES) }
                    )
                }
                HeaderButton(label = "车间主任", onClick = { onNavigate(Routes.PROFILE) })
                IconButton(onClick = { showActions = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
                    DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                        DropdownMenuItem(
                            text = { Text("刷新工作台") },
                            onClick = { showActions = false; onRefresh() }
                        )
                        if (user.hasPermission(Perm.PURCHASE_QUERY)) {
                            DropdownMenuItem(
                                text = { Text("采购") },
                                onClick = { showActions = false; onNavigate(Routes.PURCHASE_LIST) }
                            )
                        }
                        if (user.hasRole(Roles.INSPECTOR) && user.hasPermission(Perm.DEBUG_INSPECTION_POOL)) {
                            DropdownMenuItem(
                                text = { Text("待检池") },
                                onClick = { showActions = false; onNavigate(Routes.INSPECTION_POOL) }
                            )
                        }
                        if (user.hasPermission(Perm.TODO_QUERY)) {
                            DropdownMenuItem(
                                text = { Text("个人待办记录") },
                                onClick = { showActions = false; onNavigate(Routes.TODOS) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("待同步照片") },
                            onClick = { showActions = false; onNavigate(Routes.PENDING_PHOTOS) }
                        )
                    }
                }
            }
            Text("工单工作台", style = MaterialTheme.typography.titleLarge)
            val identity = listOfNotNull(user.displayLabel.takeIf { it.isNotBlank() }, workshopName).joinToString(" · ")
            if (identity.isNotBlank()) {
                Text(identity, style = MaterialTheme.typography.bodySmall, color = HeaderMuted)
            }
        }
    }
}

@Composable
private fun HeaderButton(label: String, onClick: () -> Unit, count: Long = 0) {
    Surface(
        onClick = onClick,
        modifier = Modifier.padding(start = 4.dp).heightIn(min = 40.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
        color = Color.White.copy(alpha = 0.10f),
        contentColor = Color.White
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            if (count > 0) {
                Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFC599))
            }
        }
    }
}

@Composable
private fun WorkbenchMetrics(
    waitAccept: Long?,
    waitInspect: Long?,
    pendingTodos: Long?,
    onWaitAccept: () -> Unit,
    onWaitInspect: () -> Unit,
    onTodos: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WorkbenchMetric("待接单", waitAccept, "单", Modifier.weight(1f), onWaitAccept)
            VerticalDivider(Modifier.height(46.dp))
            WorkbenchMetric("待检验", waitInspect, "单", Modifier.weight(1f), onWaitInspect)
            if (pendingTodos != null) {
                VerticalDivider(Modifier.height(46.dp))
                WorkbenchMetric("待办", pendingTodos, "项", Modifier.weight(1f), onTodos)
            }
        }
    }
}

@Composable
private fun WorkbenchMetric(label: String, value: Long?, unit: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value?.toString() ?: "—", style = MaterialTheme.typography.titleLarge)
                if (value != null) {
                    Text(unit, modifier = Modifier.padding(start = 3.dp, bottom = 2.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun WorkbenchTypeSelector(selected: WorkbenchOrderType, onSelect: (WorkbenchOrderType) -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(3.dp)) {
            WorkbenchOrderType.entries.forEach { type ->
                val active = type == selected
                Surface(
                    modifier = Modifier.weight(1f).selectable(selected = active, role = Role.Tab, onClick = { onSelect(type) }),
                    shape = RoundedCornerShape(7.dp),
                    border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                    color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                    contentColor = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    Row(
                        modifier = Modifier.heightIn(min = 42.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(type.label, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkbenchDateHeader(group: WorkbenchDateGroupDto, expanded: Boolean, today: Boolean, onClick: () -> Unit) {
    val weekday = LocalDate.parse(group.date).format(Weekday)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(group.date, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(if (today) "今天" else weekday, style = MaterialTheme.typography.labelSmall)
            Text(
                "${group.count} 单",
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开"
            )
        }
    }
}

@Composable
private fun WorkbenchOrderCard(order: WorkbenchOrderDto, onOpen: () -> Unit) {
    val debug = order.type == "DEBUG"
    val title = if (debug) {
        listOfNotNull(order.machineCode, order.machineName).joinToString(" ").ifBlank { "调试单" }
    } else {
        order.objectName ?: order.machineName ?: "维修单"
    }
    val description = if (debug) {
        listOfNotNull(order.productModel, order.processName).joinToString(" · ")
    } else {
        order.faultDescription.orEmpty()
    }
    val dateLabel = when (order.groupDateSource) {
        "FIRST_DISPATCH" -> "首次派单"
        "REPORTED" -> "报修"
        else -> "创建"
    }

    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                StatusChip(
                    text = if (debug) Labels.debugStatus(order.status) else Labels.repairStatus(order.status),
                    tone = StatusTone.of(order.status)
                )
            }
            if (description.isNotBlank()) {
                Text(description, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(
                "${if (debug) "调试单" else "维修单"} · ${order.orderNo}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                listOfNotNull(
                    order.assigneeSnapshot.snapshotDisplayName(),
                    "$dateLabel ${TimeUtil.displayShort(order.groupedAt)}"
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun WorkbenchBottomNavigation(
    user: UserVo,
    selected: String,
    onNavigate: (String) -> Unit,
    pendingTodos: Long = 0,
    activeOrders: Long = 0,
    unreadMessages: Long = 0
) {
    val tabs = buildList {
        add(Triple(Routes.HOME, "工单", activeOrders))
        add(Triple(Routes.DIRECTOR_TODOS, "待办", pendingTodos))
        add(Triple(Routes.DIRECTOR_STATISTICS, "统计", 0L))
        if (user.hasPermission(Perm.MESSAGE_QUERY)) add(Triple(Routes.MESSAGES, "消息", unreadMessages))
    }

    HorizontalDivider()
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        tabs.forEach { (route, label, count) ->
            NavigationBarItem(
                selected = route == selected,
                onClick = { if (route != selected) onNavigate(route) },
                icon = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = MaterialTheme.typography.labelLarge)
                        if (count > 0) StatusChip(count.toString(), Tone.INFO)
                    }
                }
            )
        }
    }
}
