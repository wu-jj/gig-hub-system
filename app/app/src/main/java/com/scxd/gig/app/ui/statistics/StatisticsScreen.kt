package com.scxd.gig.app.ui.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.StatisticsSummary
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.core.util.snapshotDisplayName
import kotlinx.coroutines.ensureActive
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    apiClient: ApiClient,
    type: String,
    onOrderClick: (String, String) -> Unit,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val debug = type == "DEBUG"
    var period by rememberSaveable(type) { mutableStateOf("DAY") }
    var date by rememberSaveable(type) { mutableStateOf(LocalDate.now(ZoneId.of("Asia/Hong_Kong")).toString()) }
    var machine by rememberSaveable(type) { mutableStateOf("") }
    var assignee by rememberSaveable(type) { mutableStateOf("") }
    var product by rememberSaveable(type) { mutableStateOf("") }
    var process by rememberSaveable(type) { mutableStateOf("") }
    var faultType by rememberSaveable(type) { mutableStateOf("") }
    var metric by rememberSaveable(type) { mutableStateOf<String?>(null) }
    var page by rememberSaveable(type) { mutableStateOf(1) }
    var applied by rememberSaveable(type) {
        mutableStateOf(arrayListOf(date, "", "", "", "", ""))
    }
    var refresh by remember { mutableStateOf(0) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var summary by remember(type) { mutableStateOf<StatisticsSummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val labels = if (debug) debugStats else repairStats

    LaunchedEffect(type, period, metric, page, refresh) {
        val parsedDate = runCatching { LocalDate.parse(applied[0]) }.getOrNull()
        val userId = applied[2].toLongOrNull()
        if (parsedDate == null || (applied[2].isNotEmpty() && (userId == null || userId <= 0))) {
            error = "请输入有效日期和人员编号"
            loading = false
            return@LaunchedEffect
        }
        error = null
        loading = true
        val result = apiData {
            apiClient.service.statistics(
                type.lowercase(Locale.ROOT), parsedDate.toString(), period, metric, page,
                applied[1].ifEmpty { null }, userId, applied[3].ifEmpty { null },
                applied[4].ifEmpty { null }, applied[5].ifEmpty { null }
            )
        }
        ensureActive()
        result.onSuccess { summary = it }.onFailure { error = it.message ?: "统计查询失败" }
        loading = false
    }
    Scaffold(bottomBar = bottomBar, topBar = {
        TopAppBar(
            title = { Text(if (debug) "调试统计" else "维修统计") },
            navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
            actions = { TextButton(onClick = { showFilters = !showFilters }) { Text("筛选") } }
        )
    }) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row {
                    TextButton(onClick = { period = "DAY"; page = 1 }) { Text(if (period == "DAY") "按日 ✓" else "按日") }
                    TextButton(onClick = { period = "MONTH"; page = 1 }) { Text(if (period == "MONTH") "按月 ✓" else "按月") }
                }
                OutlinedTextField(date, { date = it }, label = { Text("日期（YYYY-MM-DD）") }, singleLine = true)
                if (showFilters) {
                    OutlinedTextField(machine, { machine = it }, label = { Text("机台号或名称") }, singleLine = true)
                    OutlinedTextField(assignee, { assignee = it }, label = { Text("人员编号") }, singleLine = true)
                    if (debug) {
                        OutlinedTextField(product, { product = it }, label = { Text("产品型号") }, singleLine = true)
                        OutlinedTextField(process, { process = it }, label = { Text("工序") }, singleLine = true)
                    } else {
                        OutlinedTextField(faultType, { faultType = it }, label = { Text("故障类型") }, singleLine = true)
                    }
                }
                Button(onClick = {
                    applied = arrayListOf(date, machine, assignee, product, process, faultType)
                        .mapTo(arrayListOf()) { it.trim() }
                    metric = null
                    page = 1
                    refresh++
                }) { Text("查询") }
                if (loading) Text("正在加载")
                error?.let { Text(it) }
            }
            val result = summary
            if (result != null && !loading && error == null) {
                item {
                    val scope = if (result.scope == "SELF") "本人" else "本车间"
                    val end = LocalDate.parse(result.before).minusDays(1)
                    Text("$scope · ${result.from} 至 $end")
                    val total = result.totals["total"] ?: 0.0
                    if (debug) {
                        val rate = if (total > 0) number((result.totals["completed"] ?: 0.0) * 100 / total) + "%" else "无数据"
                        Text("完成率 $rate")
                    }
                }
                items(labels) { stat ->
                    val value = result.totals[stat.key]
                    val sample = stat.sampleKey?.let { "（${number(result.totals[it] ?: 0.0)} 单）" }.orEmpty()
                    val display = value?.let { number(it) + if (stat.sampleKey == null) "" else " 分钟" } ?: "无数据"
                    TextButton(
                        onClick = { metric = stat.metric; page = 1 },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("${stat.label} $display$sample") }
                }
                if (result.personnel.isNotEmpty()) {
                    item { Text("首次派单人员") }
                    items(result.personnel, key = { it.assigneeId }) { person ->
                        val name = person.assigneeSnapshot.snapshotDisplayName() ?: "#${person.assigneeId}"
                        TextButton(onClick = {
                            assignee = person.assigneeId.toString()
                            applied = ArrayList(applied).apply { set(2, assignee) }
                            metric = "TOTAL"
                            page = 1
                            refresh++
                        }) {
                            Text("$name · 总计 ${person.total} · 合格 ${person.completed} · 未完 ${person.active}")
                        }
                    }
                }
                metric?.let { selected ->
                    item { Text(labels.first { it.metric == selected }.label + "明细") }
                    if (result.orders.isEmpty()) item { Text("暂无工单") }
                    items(result.orders, key = { it.orderNo }) { order ->
                        TextButton(onClick = { onOrderClick(type, order.orderNo) }) {
                            Text(listOfNotNull(order.orderNo, order.machineName, statusText(order.status)).joinToString(" · "))
                        }
                    }
                    item {
                        Row {
                            TextButton(onClick = { page-- }, enabled = page > 1) { Text("上一页") }
                            TextButton(onClick = { page++ }, enabled = result.hasMore) { Text("下一页") }
                        }
                    }
                }
            }
        }
    }
}

private data class Stat(val key: String, val label: String, val metric: String, val sampleKey: String? = null)

private val commonStats = listOf(
    Stat("total", "有效总数", "TOTAL"), Stat("completed", "已完成", "COMPLETED"),
    Stat("active", "未完成", "ACTIVE"), Stat("rework_orders", "返工单数", "REWORK"),
    Stat("rework_count", "返工次数", "REWORK"), Stat("voided", "作废", "VOIDED")
)
private val debugStats = commonStats + listOf(
    Stat("preparing", "派前待准备", "PREPARING"), Stat("pre_dispatch_voided", "派前作废", "PRE_DISPATCH_VOIDED"),
    Stat("feedback_orders", "准备异常单数", "FEEDBACK"), Stat("feedback_count", "准备反馈次数", "FEEDBACK")
)
private val repairStats = commonStats + listOf(
    Stat("response_avg", "平均响应时长", "RESPONSE", "response_samples"),
    Stat("repair_avg", "平均维修工时", "REPAIR_TIME", "repair_samples"),
    Stat("cycle_avg", "平均修复周期", "CYCLE", "cycle_samples")
)

private fun number(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else String.format(Locale.ROOT, "%.1f", value)

private fun statusText(status: String): String = when (status) {
    "PENDING_PREP" -> "待准备"
    "WAIT_ACCEPT" -> "待接单"
    "DEBUGGING" -> "调试中"
    "WAIT_INSPECT" -> "待检验"
    "REWORKING" -> "返工中"
    "QUALIFIED" -> "合格完成"
    "VOIDED" -> "已作废"
    "ACCEPTED" -> "已接单"
    "WAIT_COORDINATION" -> "待协调"
    "WAIT_HANDOVER" -> "待交接"
    "REPAIRING" -> "维修中"
    "PURCHASING" -> "采购中"
    "WAIT_CONFIRM" -> "待验收"
    "SUCCESS" -> "维修成功"
    else -> status
}
