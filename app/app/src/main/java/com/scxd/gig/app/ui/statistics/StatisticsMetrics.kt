package com.scxd.gig.app.ui.statistics

import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.StatisticsTiming
import kotlin.math.roundToLong

/** 数值颜色只标记指标语义。人数、次数、比率和下钻单数各自取对应字段。 */
internal enum class MetricTone { NORMAL, GREEN, AMBER, BRICK, VIOLET }

internal data class StatisticsCard(
    val metric: String?,
    val label: String,
    val value: String,
    val hint: String,
    val count: Long?,
    val tone: MetricTone = MetricTone.NORMAL,
    val detail: String = label
)

/** 以千分比四舍五入，整百分比不显示多余的小数位。无分母不得展示成 0%。 */
private fun rate(numerator: Double?, denominator: Double?): String {
    if (numerator == null || denominator == null || denominator <= 0) return "无数据"
    val tenths = (numerator * 1000 / denominator).roundToLong()
    return if (tenths % 10 == 0L) "${tenths / 10}%" else "${tenths / 10}.${tenths % 10}%"
}

internal fun completionRate(totals: Map<String, Double?>) = rate(totals["completed"], totals["total"])

internal fun StatisticsTiming.sample(label: String, value: Long?, finished: Boolean = true): String = when {
    anomaly?.split('、')?.contains(label) == true || (value != null && value < 0) -> "数据异常"
    !finished -> "未完成"
    else -> TimeUtil.minutesText(value, "未采集")
}

/** 在办单已有完工轮次时展示累计分钟；倒置轮次另有异常提示，不覆盖其他有效轮次。 */
internal fun StatisticsTiming.repairSample(done: Boolean): String =
    if (!done && repairMinutes != null && repairMinutes >= 0) TimeUtil.minutesText(repairMinutes, "未采集")
    else sample("维修工时", repairMinutes, done)

/** 主卡顺序与原型一致。旧服务未提供样本字段时保留无数据提示，不允许按不存在的指标下钻。 */
internal fun statisticsCards(debug: Boolean, totals: Map<String, Double?>): List<StatisticsCard> {
    fun count(key: String) = totals[key]?.toLong()
    fun amount(metric: String, key: String, label: String, hint: String, tone: MetricTone = MetricTone.NORMAL) =
        StatisticsCard(metric, label, count(key)?.toString() ?: "无数据", hint, count(key), tone)
    fun duration(metric: String, key: String, label: String, hint: String, detail: String): StatisticsCard {
        val samples = count("${key}_samples")
        val minutes = totals["${key}_avg"]?.takeIf { it >= 0 && samples != null && samples > 0 }?.roundToLong()
        return StatisticsCard(metric, label, TimeUtil.minutesText(minutes, "无数据"), hint, samples, detail = detail)
    }
    val total = amount("TOTAL", "total", if (debug) "总单数" else "报修单", if (debug) "有效派单" else "有效报修")
    val cancelled = count("all_voided") ?: count("voided")
    val voided = StatisticsCard(if (debug && "all_voided" in totals) "ALL_VOIDED" else "VOIDED",
        "已作废", cancelled?.toString() ?: "无数据", "单列", cancelled)
    if (debug) return listOf(
        total,
        amount("COMPLETED", "completed", "合格完成", "检验合格", MetricTone.GREEN),
        amount("ACTIVE", "active", "未完成", "含待准备/待检/返工", MetricTone.AMBER),
        amount("REWORK", "rework_orders", "返工单", "唯一单 · 返工 ${count("rework_count") ?: "—"} 次", MetricTone.BRICK),
        amount("PREPARING", "preparing", "派前准备", "尚无首次派单", MetricTone.VIOLET),
        amount("FEEDBACK", "feedback_orders", "准备异常", "反馈 ${count("feedback_count") ?: "—"} 次"),
        voided,
        StatisticsCard(null, "完成率", completionRate(totals), "合格 ÷ 有效派单", null)
    )
    val base = count("on_time_base")
    val onTime = count("on_time")
    val firstFix = rate(totals["first_fix"], totals["completed"])
    return listOf(
        // 两条业务线共用总单数和合格完成的明细标题，摘要标签保留维修用语。
        total.copy(detail = "总单数"),
        amount("COMPLETED", "completed", "维修成功", "主任确认", MetricTone.GREEN).copy(detail = "合格完成"),
        amount("ACTIVE", "active", "在办", "未成功未作废", MetricTone.AMBER),
        StatisticsCard("ON_TIME", "按时", if (base != null && base > 0 && onTime != null) "$onTime/$base" else "无数据",
            "有期望时间样本", onTime, detail = "按时完成"),
        StatisticsCard("REWORK", "返工/一次修复", "${count("rework_orders") ?: "—"} / $firstFix",
            "唯一单", count("rework_orders"), detail = "返工单"),
        duration("RESPONSE", "response", "响应均值", "接单→到岗", "响应样本"),
        duration("REPAIR_TIME", "repair", "维修工时", "含待料", "维修工时样本"),
        duration("WAIT", "wait", "待料均值", "另列", "待料样本"),
        duration("CYCLE", "cycle", "修复周期", "报修→确认", "修复周期样本"),
        voided
    )
}

/** 异常处理后数量可能归零，此时保留选中入口，直到用户收起空明细。 */
internal fun extraCards(debug: Boolean, totals: Map<String, Double?>, selected: String?) = buildList {
    fun addIfPresent(key: String, label: String, metric: String) {
        val count = totals[key]?.toLong()?.takeIf { it > 0 || metric == selected } ?: return
        add(StatisticsCard(metric, label, count.toString(), "", count))
    }
    if (debug) addIfPresent("pre_dispatch_voided", "派前作废", "PRE_DISPATCH_VOIDED")
    else {
        addIfPresent("abnormal_orders", "计时异常", "ABNORMAL")
        addIfPresent("missing_orders", "成功单计时缺失", "MISSING")
    }
}
