package com.scxd.gig.app.ui.home

import com.scxd.gig.app.data.model.WorkbenchFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkbenchStateTest {

    @Test
    fun `默认展开当天并折叠历史日期`() {
        val state = WorkbenchViewModel.UiState(today = "2026-12-11")

        assertTrue(state.isExpanded("2026-12-11"))
        assertFalse(state.isExpanded("2026-12-10"))
    }

    @Test
    fun `用户开合选择在切换状态时仍生效`() {
        val state = WorkbenchViewModel.UiState(
            today = "2026-12-11",
            expansion = mapOf("2026-12-11" to false, "2026-12-10" to true)
        ).copy(type = WorkbenchOrderType.DEBUG, status = WorkbenchStatus.WAIT_INSPECT)

        assertFalse(state.isExpanded("2026-12-11"))
        assertTrue(state.isExpanded("2026-12-10"))
    }
    @Test
    fun `分组和分页一致传递所有筛选维度`() {
        val filters = WorkbenchFilters(
            from = "2026-12-01",
            to = "2026-12-11",
            machine = "M01",
            assigneeId = 42,
            process = "试切",
            preparationStatus = "UNFINISHED",
            orderNo = "DBG42"
        )
        val orderQuery = mapOf("machine" to "M01", "assigneeId" to "42", "process" to "试切",
            "preparationStatus" to "UNFINISHED", "orderNo" to "DBG42")
        assertEquals(orderQuery, filters.query(includeDateRange = false))
        assertEquals(orderQuery + mapOf("from" to "2026-12-01", "to" to "2026-12-11"),
            filters.query(includeDateRange = true))
        assertTrue(filters.debugOnly())
        assertFalse(filters.withoutDebugFilters().debugOnly())
    }

    @Test
    fun `日期输入校验包含实际日期和区间顺序`() {
        assertNotNull(validateWorkbenchDates("2026-02-29", null))
        assertNotNull(validateWorkbenchDates("2026-12-11", "2026-12-10"))
        assertNull(validateWorkbenchDates(null, "2026-12-11"))
        assertNull(validateWorkbenchDates("2026-12-11", "2026-12-11"))
    }

    @Test
    fun `产品与故障类型按业务查询且不允许互斥条件混用`() {
        val debug = WorkbenchFilters(product = "产品A", orderNo = "12%_")
        val repair = WorkbenchFilters(faultType = "MECHANICAL")
        assertEquals(mapOf("product" to "产品A", "orderNo" to "12%_"), debug.query(false))
        assertEquals(mapOf("faultType" to "MECHANICAL"), repair.query(true))
        assertNull(validateWorkbenchDimensions(debug))
        assertNull(validateWorkbenchDimensions(repair))
        assertNotNull(validateWorkbenchDimensions(debug.copy(faultType = repair.faultType)))
    }

}
