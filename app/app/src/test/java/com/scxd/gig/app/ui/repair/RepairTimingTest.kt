package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.data.model.RepairRoundDto
import com.scxd.gig.app.data.model.RepairTimingDto
import com.scxd.gig.app.data.model.RepairWaitRecordDto
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RepairTimingTest {
    private val start = "2026-12-11T08:15:00"
    private val end = "2026-12-11T09:15:00"
    private val order = RepairOrderDto(status = "SUCCESS", currentRoundNo = 1, acceptedAt = "2026-12-11T08:05:00",
        dispatchedAt = "2026-12-11T08:00:00", doneAt = "2026-12-11T09:20:00")
    private val round = RepairRoundDto(1, startedAt = start, finishedAt = end)
    private val timing = RepairTimingDto(responseMinutes = 10, repairMinutes = 60, waitMinutes = 30, cycleMinutes = 80)
    private val detail = RepairOrderDetailDto(order, rounds = listOf(round), timing = timing)

    @Test
    fun `待料并集不再相加也不从已完工时中扣减，独立停机未采集不替代`() {
        val wait = RepairWaitRecordDto(startedAt = start, endedAt = "2026-12-11T08:45:00", minutes = 30)
        val rows = detail.copy(waitRecords = listOf(wait, wait)).timingRows().toMap()
        assertEquals("10 分钟", rows["响应时长"])
        assertEquals("1 小时", rows["已完轮工时"])
        assertEquals("30 分钟", rows["已结待料"])
        assertEquals("1 小时 20 分钟", rows["修复周期"])
        assertEquals("未采集", rows["停机时长"])
    }

    @Test
    fun `返工在办与成功漏采分开，不能把已结单轮当作完整工时`() {
        val progress = detail.copy(order = order.copy(status = "REWORKING", currentRoundNo = 2),
            rounds = listOf(round, RepairRoundDto(2, startedAt = end)),
            timing = timing.copy(currentRoundElapsedMinutes = 20, openWaitMinutes = 10, hasOpenWait = true))
        val rows = progress.timingRows().toMap()
        assertEquals("1 小时", rows["已完轮工时"])
        assertEquals("20 分钟", rows["本轮已历时"])
        assertEquals("10 分钟", rows["待料暂估"])
        assertEquals("未完成", rows["修复周期"])
        val missing = progress.copy(order = order.copy(currentRoundNo = 2)).timingRows().toMap()
        assertEquals("未采集完整", missing["已完轮工时"])
        assertFalse(missing.containsKey("本轮已历时"))
    }

    @Test
    fun `次序异常先于分钟截断判定，异常字段兼容旧服务`() {
        val legacy = Json.decodeFromString<RepairTimingDto>("""{"responseMinutes":0}""")
        assertFalse(legacy.abnormal)
        val updated = Json.decodeFromString<RepairTimingDto>("""{"abnormal":true,"anomalies":["响应倒置"]}""")
        assertTrue(updated.abnormal)
        assertEquals("响应倒置", updated.anomalies.single())
        val rows = detail.copy(order = order.copy(acceptedAt = "2026-12-11T08:15:01", downtimeStart = end, downtimeEnd = start),
            rounds = listOf(round.copy(finishedAt = "2026-12-11T08:14:59")), timing = legacy).timingRows().toMap()
        assertEquals("数据异常", rows["响应时长"])
        assertEquals("数据异常", rows["已完轮工时"])
        assertEquals("数据异常", rows["停机时长"])
        assertEquals("数据异常", timingText(-1L))
        assertEquals("0 分钟", timingText(0L))
    }
}
