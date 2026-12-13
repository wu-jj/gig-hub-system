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
import com.scxd.gig.app.ui.debug.OrderSummary
import com.scxd.gig.app.ui.common.StatusTone
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.navigation.Routes
import com.scxd.gig.app.ui.navigation.WorkbenchBottomNavigation
import com.scxd.gig.app.ui.navigation.canMonitor
import com.scxd.gig.app.ui.navigation.hasDirectorWorkbench
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.sp
import androidx.compose.material3.TextButton
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HeaderBlue = Color(0xFF153251)
private val HeaderMuted = Color(0xFFCDDAE8)
private val Weekday = DateTimeFormatter.ofPattern("EEE", Locale.SIMPLIFIED_CHINESE)

/** 派单和附加业务菜单只携带展示名称与已授权的跳转路由。 */
internal data class WorkbenchChoice(val label: String, val route: String)

/** 主任工作台保留管理入口，进入后再由服务端核验具体车间范围。 */
internal fun workbenchMenu(user: UserVo): List<WorkbenchChoice> = buildList {
    if (!user.hasDirectorWorkbench()) return@buildList
    if (user.canMonitor()) add(WorkbenchChoice("领导管理", Routes.MONITOR))
    if (user.hasPermission(Perm.PURCHASE_QUERY)) add(WorkbenchChoice("采购", Routes.PURCHASE_LIST))
    if (user.hasRole(Roles.INSPECTOR) && user.hasPermission(Perm.DEBUG_INSPECTION_POOL)) {
        add(WorkbenchChoice("待检池", Routes.INSPECTION_POOL))
    }
    if (user.hasPermission(Perm.TODO_QUERY)) add(WorkbenchChoice("个人待办记录", Routes.TODOS))
    add(WorkbenchChoice("待同步照片", Routes.PENDING_PHOTOS))
}

/** 状态值为空表示查询全部。 */
private data class WorkbenchStatusChoice(val label: String, val value: WorkbenchStatus?)

/** 主任首页。顶部指标按全车间计数，工单区域跟随类型、状态和组合条件查询。 */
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("本车间工单", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    summary?.let {
                        val basis = when (state.type) {
                            WorkbenchOrderType.DEBUG -> "派单日期"
                            WorkbenchOrderType.REPAIR -> "报修日期"
                            WorkbenchOrderType.ALL -> "派单 / 报修日期"
                        }
                        Text("按$basis · ${it.total} 单", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // 组合筛选保留为标题操作，避免额外一整行输入框挤压工单区。
                    TextButton(onClick = { viewModel.loadPeople(); showFilters = true }) {
                        val count = state.filters.query(includeDateRange = true).size
                        Text(if (count == 0) "组合筛选" else "筛选 ($count)", fontSize = 12.sp)
                    }
                }
            }

            val error = state.groupsError
            when {
                state.groupsLoading && summary == null -> item { LoadingBlock() }
                error != null -> item { ErrorBlock(message = error, onRetry = viewModel::refresh) }
                summary?.groups.isNullOrEmpty() -> item { EmptyBlock("暂无匹配工单\n请调整工单类型或状态筛选。") }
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
                            WorkbenchOrderCard(order = order, workshop = state.workshopName ?: user.workshopId?.let { "#$it" }, onOpen = {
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

            item {
                Text("调试单按首次派单日期归组，未派单按创建日期；维修单按报修日期归组。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                HeaderButton(label = "车间主任", role = true, onClick = { onNavigate(Routes.PROFILE) })
                IconButton(onClick = { showActions = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
                    DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                        DropdownMenuItem(
                            text = { Text("刷新工作台") },
                            onClick = { showActions = false; onRefresh() }
                        )
                        workbenchMenu(user).forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item.label) },
                                onClick = { showActions = false; onNavigate(item.route) }
                            )
                        }
                    }
                }
            }
            Text("工单工作台", fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            val identity = listOfNotNull(user.displayLabel.takeIf { it.isNotBlank() }, workshopName).joinToString(" · ")
            if (identity.isNotBlank()) {
                Text(identity, style = MaterialTheme.typography.bodySmall, color = HeaderMuted, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun HeaderButton(label: String, onClick: () -> Unit, count: Long = 0, role: Boolean = false) {
    Box(Modifier.padding(start = 6.dp)) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(if (role) 20.dp else 8.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
            color = Color.White.copy(alpha = 0.10f),
            contentColor = Color.White
        ) {
            Row(
                modifier = Modifier.heightIn(min = 32.dp).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (role) {
                    Surface(shape = RoundedCornerShape(5.dp), color = Color.White.copy(alpha = 0.18f)) {
                        Text("主", modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
        }
        if (count > 0) {
            Surface(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = 2.dp),
                color = Color(0xFFE4572E), shape = RoundedCornerShape(10.dp)) {
                Text(if (count > 99) "99+" else count.toString(), Modifier.padding(horizontal = 4.dp),
                    color = Color.White, style = MaterialTheme.typography.labelSmall)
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
            VerticalDivider(Modifier.height(66.dp))
            WorkbenchMetric("待检验", waitInspect, "单", Modifier.weight(1f), onWaitInspect)
            if (pendingTodos != null) {
                VerticalDivider(Modifier.height(66.dp))
                WorkbenchMetric("待办", pendingTodos, "项", Modifier.weight(1f), onTodos)
            }
        }
    }
}

/** 将数字和单位单独排版，工作台与首页共用；空值表示指标尚未返回。 */
@Composable
internal fun WorkbenchMetric(label: String, value: Long?, unit: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value?.toString() ?: "—", fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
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
        color = Color(0xFFF1F5FA)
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
                        modifier = Modifier.heightIn(min = 36.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(type.label, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkbenchDateHeader(group: WorkbenchDateGroupDto, expanded: Boolean, today: Boolean, onClick: () -> Unit) {
    val weekday = TimeUtil.parse(group.date)?.format(Weekday).orEmpty()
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
            Text(weekday, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (today) {
                Surface(shape = RoundedCornerShape(4.dp), color = Color(0xFFE9F1FC), border = BorderStroke(1.dp, Color(0xFFC6DBF8))) {
                    Text("今天", Modifier.padding(horizontal = 5.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF12508F))
                }
            }
            Text(
                "${group.count} 单",
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
            Text(if (expanded) "收起" else "展开", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
        }
    }
}

/** 主任列表与准备待办共用摘要。标题取调试产品或报修机台，摘要缺值时保留设备名称。 */
@Composable
internal fun WorkbenchOrderCard(order: WorkbenchOrderDto, workshop: String?, onOpen: () -> Unit) {
    val debug = order.type == "DEBUG"
    val machine = order.machineCode ?: order.machineName
    val title = if (debug) order.productModel ?: "调试单" else machine ?: order.objectName ?: "维修单"
    val description = if (debug) {
        listOfNotNull(order.processName, machine?.let { "机台 $it" }, order.machineName?.takeIf { it != machine })
    } else {
        listOfNotNull(order.objectName, order.machineName?.takeIf { it != machine }, order.faultDescription)
    }
    val dateLabel = when (order.groupDateSource) {
        "FIRST_DISPATCH" -> "派单"
        "REPORTED" -> "报修"
        else -> "创建"
    }
    val assignee = order.assigneeSnapshot.snapshotDisplayName()
    val hint = when (order.status) {
        "PENDING_PREP" -> "待准备 · 确认准备或处理反馈"
        "WAIT_ACCEPT" -> "等待 ${assignee ?: if (debug) "调试员" else "维修员"} 接单"
        "WAIT_INSPECT" -> "等待检验判定"
        "PURCHASING" -> "采购中 · 跟进物料进度"
        "WAIT_CONFIRM" -> "待到场确认或退回返工"
        "VOIDED" -> "已作废 · 保留原始记录"
        "QUALIFIED", "SUCCESS" -> "已完成 · 查看记录"
        else -> Labels.stateLabel(order.status)
    }
    OrderSummary(
        title = title, subtitle = description.distinct().joinToString(" · "),
        status = if (debug) Labels.debugStatus(order.status) else Labels.repairStatus(order.status),
        tone = StatusTone.of(order.status),
        facts = listOf("车间" to workshop, "机台" to machine, (if (debug) "调试员" else "维修员") to assignee),
        footer = "${if (debug) "调试单" else "维修单"} · ${order.orderNo} · $dateLabel ${TimeUtil.displayShort(order.groupedAt)}",
        hint = hint, action = if (order.status == "PENDING_PREP") "处理准备" else "查看",
        onOpen = onOpen
    )
}
