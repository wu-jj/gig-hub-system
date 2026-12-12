package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairTimingDto

/** 旧服务端时间差不足一分钟时可能截断为零，倒置要在原始时间上判断。 */
internal fun reversed(start: String?, end: String?): Boolean {
    val from = TimeUtil.parse(start) ?: return false
    val to = TimeUtil.parse(end) ?: return false
    return to < from
}

internal fun timingText(minutes: Long?, abnormal: Boolean = false): String = when {
    abnormal || (minutes != null && minutes < 0) -> "数据异常"
    else -> TimeUtil.minutesText(minutes, "未采集")
}

/** 采用服务端的轮次合计与待料并集，不按照片或采购版本重新累计。 */
internal fun RepairOrderDetailDto.timingRows(): List<Pair<String, String>> {
    val values = timing ?: RepairTimingDto()
    val finished = order?.status == "SUCCESS"
    val first = rounds.firstOrNull { it.roundNo == 1 }
    val abnormalRound = rounds.any { reversed(it.startedAt, it.finishedAt) }
    val missingRound = finished && (rounds.size != order?.currentRoundNo ||
        rounds.any { it.startedAt == null || it.finishedAt == null })
    return buildList {
        add("响应时长" to timingText(values.responseMinutes, reversed(order?.acceptedAt, first?.startedAt)))
        add("已完轮工时" to when {
            abnormalRound -> "数据异常"
            missingRound -> "未采集完整"
            else -> timingText(values.repairMinutes)
        })
        if (!finished && values.currentRoundElapsedMinutes != null) {
            add("本轮已历时" to timingText(values.currentRoundElapsedMinutes))
        }
        add("已结待料" to timingText(values.waitMinutes, waitRecords.any { reversed(it.startedAt, it.endedAt) }))
        if (values.hasOpenWait || values.openWaitMinutes != null) {
            add("待料暂估" to timingText(values.openWaitMinutes))
        }
        add("修复周期" to when {
            finished -> timingText(values.cycleMinutes, reversed(order?.dispatchedAt, order?.doneAt))
            order?.status == "VOIDED" -> "已作废"
            else -> "未完成"
        })
        add("停机时长" to timingText(values.downtimeMinutes, reversed(order?.downtimeStart, order?.downtimeEnd)))
    }
}
