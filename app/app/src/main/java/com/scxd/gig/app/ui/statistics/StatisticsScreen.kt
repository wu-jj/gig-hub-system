package com.scxd.gig.app.ui.statistics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.*
import com.scxd.gig.app.ui.common.*
import com.scxd.gig.app.ui.navigation.canViewStatistics

/** 路由仅提供首选业务线。角色与权限必须同时满足，单权限账号只展示可用的一项。 */
internal fun UserVo.statisticsTypes() = listOf("DEBUG", "REPAIR").filter { canViewStatistics(it) }

private fun title(type: String) = if (type == "DEBUG") "调试统计" else "维修统计"

/** 摘要与下钻共处一页，恢复前台时重新核验服务端授权与当前状态。 */
@Composable
internal fun StatisticsScreen(
    viewModel: StatisticsViewModel,
    type: String,
    user: UserVo,
    onOrderClick: (String, String) -> Unit,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val allowed = user.statisticsTypes()
    if (allowed.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, viewModel, user) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val current = viewModel.state.value.request
            if (current.type !in allowed) viewModel.query(current.switchTo(type.takeIf { it in allowed } ?: allowed.first()))
            viewModel.observe()
        }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val request = state.request
    if (request.type !in allowed) return
    val debug = request.type == "DEBUG"
    val workshop = user.hasRole(Roles.WORKSHOP_DIRECTOR) || (!debug && user.hasRole(Roles.REPAIR_SUPERVISOR))
    val applied = request.applied
    val result = state.result
    val list = rememberLazyListState()
    // 恢复前台时先清空数据重新鉴权。等待期间让短列表使用独立位置，避免挤掉原单返回前的滚动位置。
    val placeholder = rememberLazyListState()
    var filtering by rememberSaveable(request.type) { mutableStateOf(false) }
    var toggled by rememberSaveable(request) { mutableStateOf(emptyList<String>()) }
    var summaryOffset by rememberSaveable { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<StatisticsRequest?>(null) }
    fun navigate(next: StatisticsRequest, restore: Boolean = false) {
        if (request.metric == null && next.metric != null) summaryOffset = list.firstVisibleItemScrollOffset
        if (next.metric == null && !restore) summaryOffset = 0
        pending = next
        viewModel.query(next)
    }
    fun back() {
        if (request.metric == null) onBack() else navigate(request.summary(), restore = true)
    }
    fun apply(filters: StatisticsFilters) = navigate(StatisticsRequest(filters, type = request.type))
    fun drill(metric: String, person: Long? = request.person) =
        navigate(request.copy(metric = metric, person = person, page = 1))

    // 仅主动导航消费一次定位请求。重试、普通刷新、从原单返回均不主动滚动。
    LaunchedEffect(request, state.loading, pending) {
        if (pending != request || state.loading || result == null) return@LaunchedEffect
        if (request.metric == null) list.scrollToItem(0, summaryOffset) else list.scrollToItem(1)
        pending = null
    }
    BackHandler(enabled = request.metric != null) { back() }
    if (filtering) {
        StatisticsFilterDialog(debug, workshop, applied, { filtering = false }) {
            filtering = false
            apply(it)
        }
    }
    Scaffold(bottomBar = bottomBar, topBar = {
        GigTopBar("统计摘要", ::back)
    }) { insets ->
        val cards = result?.let { statisticsCards(debug, it.totals) }.orEmpty()
        val extra = result?.let { extraCards(debug, it.totals, request.metric) }.orEmpty()
        val selected = (cards + extra).firstOrNull { it.metric != null && it.metric == request.metric }
        LazyColumn(
            state = if (result == null) placeholder else list, modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("summary") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatisticsNotice(result?.let { it.scope == "WORKSHOP" } ?: workshop)
                    StatisticsTabs(allowed, request.type) {
                        navigate(if (it == request.type) request.summary() else request.switchTo(it))
                    }
                    PeriodFields(applied, ::apply)
                    applied.description(debug).takeIf { it.isNotEmpty() }?.let { Caption(it) }
                    if (result == null) {
                        if (state.error != null) {
                            ErrorBlock(state.error.orEmpty(), { viewModel.query() })
                            TextButton({ filtering = true }) { Text("调整筛选") }
                        } else LoadingBlock()
                        return@Column
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val range = if (applied.period == "MONTH") applied.date.take(7) else applied.date
                        Text("${title(request.type)} · $range", fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
                            color = statColor(0xFF50637A))
                        Text(if (result.scope == "SELF") user.displayLabel else result.workshopName ?: user.workshopName ?: "本车间",
                            Modifier.weight(1f), fontSize = 11.sp, lineHeight = 17.sp, color = statColor(0xFF5C6C80),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    StatisticsGrid(cards) { drill(it) }
                    if (workshop && result.scope == "WORKSHOP" && result.personnel.isNotEmpty()) {
                        Personnel(result.personnel, debug) { drill("TOTAL", it) }
                    }
                    Caption("口径：调试按首次派单日期计唯一单数，准备重派/返工不增单；维修工时为各轮到岗至完工之和，待料另列且不扣减。")
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            result.queriedAt?.let { Caption("更新于 ${TimeUtil.displayShort(it)}") }
                        }
                        TextButton({ filtering = true }) { Text("筛选", fontSize = 12.sp) }
                        TextButton({ viewModel.query() }, enabled = !state.loading) { Text("刷新", fontSize = 12.sp) }
                    }
                    if (extra.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            extra.forEach { card ->
                                Text("${card.label} ${card.value} 单 ›", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { drill(requireNotNull(card.metric)) }.padding(vertical = 8.dp))
                            }
                        }
                    }
                    if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            if (result != null && selected != null && (!state.loading || state.refreshing)) {
                statisticsDetails(result, selected, debug, request.page, toggled, { toggled = it },
                    user.hasPermission(if (debug) Perm.DEBUG_DETAIL else Perm.REPAIR_DETAIL),
                    { onOrderClick(request.type, it) }, ::back, { navigate(request.copy(page = it)) })
            }
        }
    }
}

/** 浅色主题使用原型色值，深色主题使用系统可读的前景色。 */
@Composable
internal fun statColor(value: Long, dark: Color = MaterialTheme.colorScheme.onSurface) =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) dark else Color(value)

@Composable
internal fun Caption(value: String) {
    Text(value, fontSize = 11.sp, lineHeight = 17.sp, color = statColor(0xFF5C6C80, MaterialTheme.colorScheme.onSurfaceVariant))
}

@Composable
private fun StatisticsNotice(workshop: Boolean) {
    Surface(shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, statColor(0xFFCBDEF8, MaterialTheme.colorScheme.outline)),
        color = statColor(0xFFE9F1FC, MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 9.dp)) {
            Spacer(Modifier.fillMaxHeight().width(3.dp).background(statColor(0xFF145DCA, MaterialTheme.colorScheme.primary)))
            Text("${if (workshop) "本车间" else "本人"}统计摘要 · 与 Web 同口径。调试按首次派单日期计唯一单数，派前准备与作废单列。",
                Modifier.padding(horizontal = 10.dp), fontSize = 12.sp, lineHeight = 19.sp,
                color = statColor(0xFF1B4A80, MaterialTheme.colorScheme.onPrimaryContainer))
        }
    }
}

@Composable
private fun StatisticsTabs(allowed: List<String>, active: String, onSelect: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(10.dp), color = statColor(0xFFF1F5FA, MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, statColor(0xFFDCE5F0, MaterialTheme.colorScheme.outlineVariant))) {
        Row(Modifier.fillMaxWidth().padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            allowed.forEach { type ->
                val selected = type == active
                Surface(modifier = Modifier.weight(1f).selectable(selected, role = Role.Tab, onClick = { onSelect(type) }),
                    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, statColor(0xFFC7D5E5, MaterialTheme.colorScheme.outline)) else null,
                    shape = RoundedCornerShape(7.dp)) {
                    Box(Modifier.heightIn(min = 34.dp), contentAlignment = Alignment.Center) {
                        Text(title(type), fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            color = statColor(if (selected) 0xFF153251 else 0xFF50637A))
                    }
                }
            }
        }
    }
}

/** 同排卡片等高，时长和比例可随窄屏或大字体自然换行，不截断数值。 */
@Composable
private fun StatisticsGrid(cards: List<StatisticsCard>, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cards.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().heightIn(min = 87.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { card ->
                    val tone = when (card.tone) {
                        MetricTone.GREEN -> statColor(0xFF146C35, MaterialTheme.colorScheme.secondary)
                        MetricTone.AMBER -> statColor(0xFF8A5200, MaterialTheme.colorScheme.tertiary)
                        MetricTone.BRICK -> statColor(0xFFA62A1E, MaterialTheme.colorScheme.error)
                        MetricTone.VIOLET -> statColor(0xFF5B467F, Color(0xFFDBC8FF))
                        MetricTone.NORMAL -> statColor(0xFF17263B)
                    }
                    val click = if (card.metric != null && card.count != null)
                        Modifier.clickable { onSelect(card.metric) } else Modifier
                    Surface(modifier = Modifier.weight(1f).fillMaxHeight().then(click),
                        shape = RoundedCornerShape(11.dp), border = BorderStroke(1.dp, statColor(0xFFDCE5F0, MaterialTheme.colorScheme.outlineVariant))) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
                            Caption(card.label)
                            Text(card.value, color = tone, fontWeight = FontWeight.Bold,
                                fontSize = when { card.value.length > 10 -> 16.sp; card.value.length > 7 -> 19.sp; else -> 24.sp },
                                lineHeight = 30.sp)
                            Text(card.hint, fontSize = 10.sp, lineHeight = 15.sp, color = statColor(0xFF5C6C80))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Personnel(rows: List<StatisticsPersonnel>, debug: Boolean, onPerson: (Long) -> Unit) {
    SectionCard("人员摘要", trailing = { Caption("按首次派单 / 报修日期") }) {
        rows.forEach { row ->
            HorizontalDivider(color = statColor(0xFFDCE5F0, MaterialTheme.colorScheme.outlineVariant))
            val name = row.assigneeSnapshot.snapshotDisplayName() ?: "人员 #${row.assigneeId}"
            val info = if (debug) "总 ${row.total} · 合格 ${row.completed} · 未完 ${row.active} · 返工 ${row.reworkOrders ?: "—"} · 派前 ${row.preparing ?: "—"}"
                else "报修 ${row.total} · 成功 ${row.completed} · 在办 ${row.active}"
            Text("$name · $info", fontSize = 11.sp, lineHeight = 17.sp, color = statColor(0xFF50637A),
                modifier = Modifier.fillMaxWidth().clickable { onPerson(row.assigneeId) }.padding(vertical = 6.dp))
        }
    }
}
