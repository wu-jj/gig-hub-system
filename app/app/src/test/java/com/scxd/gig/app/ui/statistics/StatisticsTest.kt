package com.scxd.gig.app.ui.statistics

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.StatisticsFilters
import com.scxd.gig.app.data.model.StatisticsSummary
import com.scxd.gig.app.data.model.StatisticsTiming
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.navigation.canViewStatistics
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class StatisticsTest {
    @Test
    fun `日月总数使用调试单口径且零分母不显示百分比`() {
        assertEquals("33.3%", completionRate(mapOf("total" to 3.0, "completed" to 1.0, "active" to 2.0)))
        assertEquals("40%", completionRate(mapOf("total" to 5.0, "completed" to 2.0, "active" to 3.0)))
        assertEquals("无数据", completionRate(mapOf("total" to 0.0, "completed" to 0.0)))
        assertEquals("0%", completionRate(mapOf("total" to 4.0, "completed" to 0.0)))
    }

    @Test
    fun `人员下钻翻页不丢机台产品工序及状态，返回恢复原条件`() {
        val filters = StatisticsFilters("2026-12-12", "MONTH", "M1", product = "型号甲", process = "精车",
            lineId = "5", status = "PENDING_PREP")
        val request = StatisticsRequest(filters)
        val next = request.copy(metric = "TOTAL", person = 9L, page = 2)
        assertEquals(filters.copy(assignee = "9"), next.applied)
        assertEquals(request, next.summary())
        assertTrue(next.applied.description(true).contains("待准备"))
        assertNull(filters.validationError())
        assertNotNull(filters.copy(assignee = "错误").validationError())
        assertNotNull(filters.copy(lineId = "0").validationError())
        assertNotNull(filters.copy(date = "2026-02-29").validationError())
    }

    @Test
    fun `维修倒置项单列且缺失未完与零时长互不替代`() {
        val timing = StatisticsTiming(responseMinutes = 0, anomaly = "维修工时、停机")
        assertEquals("0 分钟", timing.sample("响应", timing.responseMinutes))
        assertEquals("数据异常", timing.sample("维修工时", null))
        assertEquals("数据异常", timing.sample("停机", null))
        assertEquals("未采集", timing.sample("修复周期", null))
        assertEquals("未完成", timing.sample("修复周期", null, false))
    }

    @Test
    fun `待验收与返工中展示已完轮次累计值，零分钟和未完区分显示`() {
        val timing = StatisticsTiming(repairMinutes = 35)
        assertEquals("35 分钟", timing.repairSample(false))
        assertEquals("35 分钟", timing.copy(anomaly = "维修工时").repairSample(false))
        assertEquals("0 分钟", timing.copy(repairMinutes = 0).repairSample(false))
        assertEquals("未完成", timing.copy(repairMinutes = null).repairSample(false))
        assertEquals("未采集", timing.copy(repairMinutes = null).repairSample(true))
        assertEquals("数据异常", timing.copy(repairMinutes = null, anomaly = "维修工时").repairSample(true))
    }

    @Test
    fun `兼容旧版摘要与带异常说明的可空计时明细`() {
        val legacy = Json.decodeFromString<StatisticsSummary>("""{
            "scope":"SELF","from":"2026-12-12","before":"2026-12-13","totals":{"total":1,"repair_avg":null},
            "orders":[{"orderNo":"WX01","status":"SUCCESS","attribution":"2026-12-12T12:00:00"}],"hasMore":false
        }""")
        assertNull(legacy.queriedAt)
        assertNull(legacy.orders.single().timing)
        assertNull(legacy.totals["repair_avg"])
        val current = Json.decodeFromString<StatisticsTiming>("""{"repairMinutes":null,"cycleMinutes":80,"anomaly":"维修工时"}""")
        assertEquals("数据异常", current.sample("维修工时", current.repairMinutes))
        assertEquals("1 小时 20 分钟", current.sample("修复周期", current.cycleMinutes))
    }

    @Test
    fun `监控查询权限不扩大统计范围`() {
        val user = UserVo(permissionCodes = listOf(Perm.DEBUG_QUERY, Perm.REPAIR_QUERY, Perm.WORKFLOW_MONITOR))
        for (role in listOf(Roles.ADMIN, Roles.PRODUCTION_MANAGER, Roles.FACTORY_DIRECTOR, Roles.INSPECTOR)) {
            val leader = user.copy(roles = listOf(role))
            assertFalse(leader.canViewStatistics("DEBUG"))
            assertFalse(leader.canViewStatistics("REPAIR"))
        }
        val director = user.copy(roles = listOf(Roles.WORKSHOP_DIRECTOR))
        assertTrue(director.canViewStatistics("DEBUG"))
        assertTrue(director.canViewStatistics("REPAIR"))
        assertFalse(director.copy(permissionCodes = listOf(Perm.REPAIR_QUERY)).canViewStatistics("DEBUG"))
    }

    @Test
    fun `调试八卡按单下钻且派前作废计入作废总数`() {
        val cards = statisticsCards(true, mapOf("total" to 4.0, "completed" to 3.0, "rework_orders" to 1.0,
            "rework_count" to 2.0, "all_voided" to 3.0, "voided" to 2.0, "pre_dispatch_voided" to 1.0))
        assertEquals(listOf("TOTAL", "COMPLETED", "ACTIVE", "REWORK", "PREPARING", "FEEDBACK", "ALL_VOIDED", null),
            cards.map { it.metric })
        assertEquals(1L, cards[3].count)
        assertEquals("唯一单 · 返工 2 次", cards[3].hint)
        assertEquals("3", cards[6].value)
        assertEquals("75%", cards.last().value)
    }

    @Test
    fun `维修按时和返工只下钻分子或返工单，均值按有效样本四舍五入`() {
        val cards = statisticsCards(false, mapOf("completed" to 6.0, "first_fix" to 5.0, "on_time" to 2.0,
            "on_time_base" to 4.0, "rework_orders" to 3.0, "response_samples" to 2.0, "response_avg" to 0.0,
            "wait_samples" to 3.0, "wait_avg" to 60.5, "cycle_samples" to 0.0))
        assertEquals(10, cards.size)
        assertEquals("报修单", cards.first().label)
        assertEquals("总单数", cards.first().detail)
        assertEquals("合格完成", cards[1].detail)
        assertEquals("2/4", cards[3].value)
        assertEquals(2L, cards[3].count)
        assertEquals("3 / 83.3%", cards[4].value)
        assertEquals(3L, cards[4].count)
        assertEquals("0 分钟", cards[5].value)
        assertEquals("1 小时 1 分钟", cards[7].value)
        assertEquals("WAIT", cards[7].metric)
        assertEquals("无数据", cards[8].value)
    }

    @Test
    fun `单权限账号只展示获准业务，切换清除原业务明细并保留周期`() {
        val user = UserVo(roles = listOf(Roles.WORKSHOP_DIRECTOR), permissionCodes = listOf(Perm.REPAIR_QUERY))
        assertEquals(listOf("REPAIR"), user.statisticsTypes())
        val filters = StatisticsFilters("2026-12-10", "MONTH", product = "甲")
        val switched = StatisticsRequest(filters, "TOTAL", 7, 2).switchTo("REPAIR")
        assertEquals(StatisticsRequest(StatisticsFilters(filters.date, "MONTH"), type = "REPAIR"), switched)
        assertEquals(switched, switched.copy(metric = "WAIT").summary())
    }

    @Test
    fun `原单按归属日降序分组并去重`() {
        val summary = Json.decodeFromString<StatisticsSummary>("""{
            "scope":"WORKSHOP","workshopName":"一车间","from":"2026-12-01","before":"2027-01-01","totals":{},
            "orders":[{"orderNo":"WX01","status":"SUCCESS","attribution":"2026-12-10T12:00:00"},
                      {"orderNo":"WX02","status":"SUCCESS","attribution":"2026-12-11T12:00:00"},
                      {"orderNo":"WX02","status":"SUCCESS","attribution":"2026-12-11T12:00:00"}],"hasMore":false
        }""")
        val groups = summary.dateGroups()
        assertEquals(listOf("2026-12-11", "2026-12-10"), groups.map { it.key })
        assertEquals("WX02", groups.first().value.single().orderNo)
    }

    @Test
    fun `明细默认仅展开今天并支持分别切换历史和今天`() {
        val today = LocalDate.of(2026, 12, 12)
        val yesterday = today.minusDays(1).toString()
        assertTrue(dateExpanded(today.toString(), today, emptyList()))
        assertFalse(dateExpanded(yesterday, today, emptyList()))
        val toggled = listOf(today.toString(), yesterday)
        assertFalse(dateExpanded(today.toString(), today, toggled))
        assertTrue(dateExpanded(yesterday, today, toggled))
    }

    @Test
    fun `同条件刷新保留明细，翻页清单，收起人员下钻后重查原范围`() {
        val summary = Json.decodeFromString<StatisticsSummary>("""{
            "scope":"WORKSHOP","from":"2026-12-12","before":"2026-12-13","totals":{"total":31},
            "orders":[{"orderNo":"WX01","status":"SUCCESS","attribution":"2026-12-12T12:00:00"}],"hasMore":true
        }""")
        val request = StatisticsRequest(StatisticsFilters("2026-12-12"), "TOTAL", person = 9L, type = "REPAIR")
        val state = StatisticsState(request, summary, loading = false)
        val refresh = state.startQuery(request)
        assertTrue(refresh.refreshing)
        assertSame(summary, refresh.result)
        val next = state.startQuery(request.copy(page = 2))
        assertFalse(next.refreshing)
        assertTrue(requireNotNull(next.result).orders.isEmpty())
        assertEquals(summary.totals, next.result?.totals)
        assertNull(state.startQuery(request.summary()).result)
        assertNull(state.startQuery(request.switchTo("DEBUG")).result)
    }
}
