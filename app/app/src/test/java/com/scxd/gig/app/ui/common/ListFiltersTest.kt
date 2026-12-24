package com.scxd.gig.app.ui.common

import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.data.model.InspectionPoolBody
import com.scxd.gig.app.data.model.InspectionPoolDto
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.ui.debug.DebugListViewModel
import com.scxd.gig.app.ui.debug.dateGroup
import com.scxd.gig.app.ui.debug.query
import com.scxd.gig.app.ui.inspection.InspectionPoolViewModel
import com.scxd.gig.app.ui.inspection.dateGroup
import com.scxd.gig.app.ui.inspection.query
import com.scxd.gig.app.ui.purchase.PurchaseListViewModel
import com.scxd.gig.app.ui.purchase.query
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListFiltersTest {
    @Test
    fun `日期支持同一天和单边范围且校验闰年和顺序`() {
        assertNull(dateRangeError("送检", " 2024-02-29 ", "2024-02-29"))
        assertNull(dateRangeError("送检", " ", "2026-02-28"))
        assertNull(dateRangeError("送检", "2026-02-28", null))
        assertNotNull(dateRangeError("申请", "2026-02-29", null))
        assertNotNull(dateRangeError("申请", null, "2026-2-8"))
        assertNotNull(dateRangeError("创建", "2026-03-01", "2026-02-28"))
        assertTrue("-2".invalidFilterId())
        assertTrue("abc".invalidFilterId())
        assertTrue("0".invalidFilterId())
        assertFalse(" 17 ".invalidFilterId())
        assertFalse("".invalidFilterId())
    }

    @Test
    fun `调试组合查询同时保留两种日期和准备结果且岗位列表始终限本人`() {
        val filters = DebugQueryBody(
            preparationStatus = "COMPLETED", machine = "A01", lineId = 4, assigneeId = 9,
            product = "样品", process = "车削", createdFrom = "2026-05-01", dispatchedTo = "2026-05-09"
        )
        val state = DebugListViewModel.UiState(filters = filters, status = "DEBUGGING", keyword = " D1 ", mineOnly = false)
        val general = filters.copy(status = "DEBUGGING", keyword = "D1")
        assertEquals(general, state.query(WorkerOrderListMode.GENERAL, 6))
        assertEquals(general.copy(assigneeId = 6, excludeWaitAccept = true), state.query(WorkerOrderListMode.ASSIGNED, 6))
        assertEquals(6L, state.copy(mineOnly = true).query(WorkerOrderListMode.GENERAL, 6).assigneeId)
    }

    @Test
    fun `待检池切换领取状态仍保留送检区间和快照条件`() {
        val filters = InspectionPoolBody(
            product = "P8", process = "铣", machine = "机台", orderNo = "D1",
            submittedFrom = "2026-05-08", submittedTo = "2026-05-08"
        )
        val state = InspectionPoolViewModel.UiState(filters = filters)
        assertEquals(filters.copy(claimState = "ALL"), state.query())
        assertEquals(filters.copy(claimState = "UNCLAIMED"), state.copy(claimState = "UNCLAIMED").query())
        assertEquals(filters.copy(claimState = "MINE"), state.copy(claimState = "MINE").query())
    }

    @Test
    fun `待检池按本轮送检日期跨页合并且午夜后复检归次日`() {
        val first = Json.decodeFromString<InspectionPoolDto>(
            """{"orderNo":"D1","dispatchDate":"2026-04-01","submittedAt":"2026-04-04T10:00:00"}"""
        )
        val second = first.copy(orderNo = "D2", submittedAt = "2026-04-04T23:59:59")
        val list = PagedState<InspectionPoolDto>()
            .withPage(PageResult(content = listOf(first), totalPages = 2), 1)
            .withPage(PageResult(content = listOf(first, second), number = 1, totalPages = 2), 2)
        val newer = first.copy(roundNo = 2, submittedAt = "2026-04-05T00:00:00")
        val groups = (list.items + newer).groupedByDate(
            group = { it.dateGroup() }, key = { "${it.orderNo}-${it.roundNo}" }
        )
        assertEquals(listOf("2026-04-05", "2026-04-04"), groups.map { it.key.date })
        assertEquals(listOf(first, second), groups.last().value)
        assertEquals(listOf(newer), groups.first().value)
        assertEquals("送检 日期未知", first.copy(submittedAt = null).dateGroup().title)
        assertEquals("送检 日期未知", first.copy(submittedAt = "错误时间").dateGroup().title)
    }

    @Test
    fun `同一天创建的未派单据和首次派单不能混组`() {
        val created = DebugOrderDto(groupBy = "CREATED", groupDate = "2026-04-01")
        assertNotEquals(created.dateGroup(), created.copy(groupBy = "DISPATCH").dateGroup())
        assertTrue(created.dateGroup().title.contains("未派单"))
    }

    @Test
    fun `采购筛选同时保留物品或规格关键词和单号条件`() {
        val filters = PurchaseQueryBody(
            repairNo = "R1", groupNo = "G2", requesterId = 9, itemKeyword = "M12",
            submittedFrom = "2026-04-07", submittedTo = "2026-04-10"
        )
        val state = PurchaseListViewModel.UiState(filters = filters, status = "ARRIVED", keyword = " P4 ", latestOnly = false)
        val expected = filters.copy(status = "ARRIVED", keyword = "P4", latestOnly = false)
        assertEquals(expected, state.query(6))
        assertEquals(expected.copy(requesterId = 6), state.copy(mineOnly = true).query(6))
    }
}
