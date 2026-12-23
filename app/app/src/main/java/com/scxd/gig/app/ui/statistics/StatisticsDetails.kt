package com.scxd.gig.app.ui.statistics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.model.StatisticsOrder
import com.scxd.gig.app.data.model.StatisticsSummary
import com.scxd.gig.app.ui.common.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 按实际归属日分组。分组数量仅统计本页，指标总数取服务端同一快照。 */
internal fun StatisticsSummary.dateGroups() = orders.distinctBy { it.orderNo }
    .groupBy { TimeUtil.displayDate(it.attribution, "日期未知") }.entries.sortedByDescending { it.key }

/** 默认仅展开香港业务日的今天，历史日期由用户主动展开。 */
internal fun dateExpanded(date: String, today: LocalDate, toggled: List<String>) =
    (date == today.toString()) != (date in toggled)

internal fun LazyListScope.statisticsDetails(
    result: StatisticsSummary, card: StatisticsCard, debug: Boolean, page: Int,
    toggled: List<String>, onToggle: (List<String>) -> Unit, canOpen: Boolean,
    onOpen: (String) -> Unit, close: () -> Unit, onPage: (Int) -> Unit
) {
    val paged = page > 1 || result.hasMore
    item("detail") {
        SectionCard("${card.detail} 明细", trailing = { TextButton(close) { Text("收起") } }) {
            Caption("${card.count ?: "—"} 单 · 与汇总同条件" + if (paged) " · 第 $page 页" else "")
            when (card.metric) {
                "WAIT" -> Caption("每单合并已结束的待料区间，合计满 1 分钟才计入均值。")
                "REPAIR_TIME" -> Caption("每单累计已完轮次的有效工时，满 1 分钟计入均值。待验收和返工中的已完轮次也计入，成功单须各轮起止完整。")
                "ON_TIME" -> Caption("有期望时间且在期望时间内确认成功的工单。")
                "REWORK" -> if (!debug) Caption("一次修复率按首轮直接成功且无返工、纠错的单数除以成功单数计算。")
            }
            if (result.orders.isEmpty()) {
                Text("该指标暂无明细", fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                Caption("切换日期或统计范围查看。")
            }
        }
    }
    val today = result.queriedAt?.let { TimeUtil.parse(it)?.toLocalDate() }
        ?: LocalDate.now(ZoneId.of("Asia/Hong_Kong"))
    result.dateGroups().forEach { (date, rows) ->
        val isToday = date == today.toString()
        val expanded = dateExpanded(date, today, toggled)
        item("day-$date") {
            Surface(Modifier.fillMaxWidth().clickable {
                onToggle(if (date in toggled) toggled - date else toggled + date)
            }, shape = RoundedCornerShape(11.dp),
                border = BorderStroke(1.dp, statColor(0xFFDCE5F0, MaterialTheme.colorScheme.outlineVariant))) {
                Row(Modifier.heightIn(min = 46.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isToday) StatusChip("今天", Tone.INFO)
                    Text(date, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Caption(TimeUtil.parse(date)?.format(DateTimeFormatter.ofPattern("EEE", Locale.CHINA)).orEmpty())
                    Spacer(Modifier.weight(1f))
                    Caption("${if (paged) "本页 " else ""}${rows.size} 单  ${if (expanded) "收起 ▴" else "展开 ▾"}")
                }
            }
        }
        if (expanded) items(rows, key = { it.orderNo }) { order ->
            OrderSample(order, result.workshopName, debug, canOpen) { onOpen(order.orderNo) }
        }
    }
    if (paged) item {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ onPage(page - 1) }, enabled = page > 1) { Text("上一页") }
            TextButton({ onPage(page + 1) }, enabled = result.hasMore) { Text("下一页") }
        }
    }
}

/** 原单跳转独立校验详情权限。异常或未采集的时长不按零分钟展示。 */
@Composable
private fun OrderSample(order: StatisticsOrder, workshop: String?, debug: Boolean, canOpen: Boolean, onOpen: () -> Unit) {
    val tone = when (order.status) {
        "QUALIFIED", "SUCCESS" -> Tone.SUCCESS
        "REWORKING" -> Tone.DANGER
        "VOIDED" -> Tone.NEUTRAL
        "PENDING_PREP", "WAIT_ACCEPT", "WAIT_INSPECT", "WAIT_CONFIRM" -> Tone.WARNING
        else -> Tone.INFO
    }
    val machine = order.machineCode ?: order.machineName ?: "—"
    val person = order.assigneeSnapshot.snapshotDisplayName() ?: "未指派"
    val event = if (!debug) "报修" else if (order.dispatched == false) "创建" else "派单"
    SectionCard(modifier = Modifier.clickable(enabled = canOpen, onClick = onOpen)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(order.title ?: machine, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Caption(listOfNotNull(order.subtitle, if (debug) "机台 $machine" else null).joinToString(" · "))
            }
            StatusChip(statusLabel(debug, order.status), tone)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrderField("车间", workshop ?: "本车间")
            OrderField("机台", machine)
            OrderField(if (debug) "调试员" else "维修员", person)
        }
        Caption("${order.orderNo} · $event ${TimeUtil.displayShort(order.attribution)}")
        if (order.preparationIncomplete) StatusChip("准备未完成", Tone.WARNING)
        if (order.urgent) StatusChip("紧急", Tone.DANGER)
        if ((order.reworkCount ?: 0) > 0 || (order.feedbackCount ?: 0) > 0) {
            Caption("返工 ${order.reworkCount ?: 0} 次" + if (debug) " · 准备反馈 ${order.feedbackCount ?: 0} 次" else "")
        }
        order.timing?.let { timing ->
            timing.anomaly?.let { NoticeBanner("数据异常 · $it 时间倒置", Tone.DANGER) }
            timing.missing?.let { NoticeBanner("未采集完整 · $it", Tone.WARNING) }
            timing.observations?.let { NoticeBanner("数据异常 · $it", Tone.WARNING) }
            val done = order.status == "SUCCESS"
            Caption("响应 ${timing.sample("响应", timing.responseMinutes)} · 工时 ${timing.repairSample(done)}")
            Caption("待料 ${timing.sample("待料", timing.waitMinutes)} · 周期 ${timing.sample("修复周期", timing.cycleMinutes, done)}")
            Caption("独立停机 ${timing.sample("停机", timing.downtimeMinutes)}")
        }
        if (canOpen) OutlinedButton(onOpen, Modifier.align(Alignment.End)) { Text("查看原单") }
    }
}

@Composable
private fun RowScope.OrderField(label: String, value: String) {
    Column(Modifier.weight(1f)) {
        Caption(label)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
