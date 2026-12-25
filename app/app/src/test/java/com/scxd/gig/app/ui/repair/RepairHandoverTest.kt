package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.data.model.RepairActionResult
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.failed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 交接结束本人主修批次，不能再用旧标题、旧操作或待同步照片提示引导原维修员办理。 */
class RepairHandoverTest {
    private val order = RepairOrderDto(repairNo = "R1", status = "ACCEPTED", assigneeId = 5, businessVersion = 1)
    private val detail = RepairOrderDetailDto(order = order, availableActions = listOf("HANDOVER"))
    private val submitting = RepairDetailViewModel.UiState(
        loading = false, detail = detail, submitting = true, user = UserVo(userId = 5)
    )
    private val receipt = RepairActionResult(repairNo = "R1", status = "WAIT_HANDOVER", businessVersion = 2)

    @Test
    fun `交接回执清除旧详情和重试提示，迟到的照片事件不能恢复办理页面`() {
        val old = submitting.copy(error = "详情加载失败", message = "操作成功")
        val state = old.afterAction(RepairAction.HANDOVER, Result.success(receipt))
        assertTrue(state.handedOver)
        assertFalse(state.submitting)
        assertFalse(state.loading)
        assertNull(state.order)
        assertNull(state.detail)
        assertNull(state.message)
        assertNull(state.error)
        assertSame(state, state.updatePhotos(emptyList(), false, "等待同步", Tone.WARNING))
    }

    @Test
    fun `拒绝冲突或断网均不触发交接成功导航`() {
        for (code in listOf(0, 400, 403, 409)) {
            val result = Result.failure<RepairActionResult>(ApiException(code, "交接失败"))
            val state = submitting.afterAction(RepairAction.HANDOVER, result)
            assertFalse(state.handedOver)
            assertFalse(state.submitting)
            assertEquals(Tone.DANGER, state.messageTone)
            assertEquals(detail, state.detail)
            if (code == 0) assertTrue(state.message.orEmpty().contains("尚未确认"))
            else assertEquals("交接失败", state.message)
        }
    }

    @Test
    fun `非本单或非待交接的回执不能提示已转主任，其他操作仍沿用原成功流程`() {
        for (invalid in listOf(receipt.copy(repairNo = "R2"), receipt.copy(status = "ACCEPTED"), RepairActionResult())) {
            val state = submitting.afterAction(RepairAction.HANDOVER, Result.success(invalid))
            assertFalse(state.handedOver)
            assertEquals(Tone.WARNING, state.messageTone)
        }
        for (action in listOf(null, RepairAction.ASSIST, RepairAction.REASSIGN)) {
            val state = submitting.afterAction(action, Result.success(receipt))
            assertFalse(state.handedOver)
            assertEquals(detail, state.detail)
            assertEquals(Tone.SUCCESS, state.messageTone)
        }
    }

    @Test
    fun `原列表只撤下已交接工单并保留查询条件，刷新失败不再恢复旧卡片`() {
        val other = order.copy(repairNo = "R2")
        val initial = RepairListViewModel.UiState(
            list = PagedState(items = listOf(order, other), page = 2, totalPages = 3, totalElements = 42, loaded = true),
            status = "ACCEPTED", keyword = "机台", mineOnly = true
        )
        val refreshed = initial.withoutHandedOver("R1")
        assertEquals(initial.copy(list = initial.list.copy(items = listOf(other), totalElements = 41)), refreshed)
        assertFalse(refreshed.canOpenRepair("R1"))
        assertTrue(refreshed.canOpenRepair("R2"))
        val failed = refreshed.copy(list = refreshed.list.failed("网络异常", 1))
        assertEquals(listOf(other), failed.list.items)
        assertFalse(failed.canOpenRepair("R1"))
        assertTrue(failed.canOpenRepair("R2"))
        assertTrue(failed.copy(list = initial.list).canOpenRepair("R1"))
        assertSame(refreshed, refreshed.withoutHandedOver("R1"))
    }
}
