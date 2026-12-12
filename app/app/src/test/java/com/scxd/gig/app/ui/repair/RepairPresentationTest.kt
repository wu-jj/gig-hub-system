package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairOrderDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 维修列表日期与原单进度按业务时间、轮次和实际动作显示。 */
class RepairPresentationTest {
    private val order = RepairOrderDto(status = "REPAIRING", currentRoundNo = 2)

    @Test
    fun `按报修日期分组且没有派工时间不借用创建时间`() {
        val ticket = order.copy(dispatchedAt = "2026-06-01T10:30:00", createdTime = "2026-05-30T09:30:00")
        assertEquals("2026-06-01", ticket.repairDateGroup().date)
        assertEquals("2026-06-02", ticket.copy(groupDate = "2026-06-02").repairDateGroup().date)
        assertNull(ticket.copy(dispatchedAt = null).repairDateGroup().date)
    }

    @Test
    fun `手动开工不标到岗且旧轮照片不能推进当前进度`() {
        val arrival = AttachmentDto(roundNo = 2, stage = STAGE_ARRIVAL)
        val completion = arrival.copy(stage = STAGE_COMPLETION)
        val detail = RepairOrderDetailDto(order = order)
        assertEquals(1, detail.repairStep())
        assertEquals(1, detail.copy(attachments = listOf(arrival.copy(roundNo = 1), completion)).repairStep())
        assertEquals(2, detail.copy(attachments = listOf(arrival)).repairStep())
        assertEquals(3, detail.copy(attachments = listOf(arrival, completion)).repairStep())
        assertEquals(4, detail.copy(order = order.copy(status = "WAIT_CONFIRM")).repairStep())
        assertEquals(5, detail.copy(order = order.copy(status = "SUCCESS")).repairStep())
        assertEquals(-1, detail.copy(order = order.copy(status = "VOIDED")).repairStep())
    }

    @Test
    fun `底栏只选取已授权的主动作`() {
        assertNull(RepairActions().primary)
        val secondary = listOf(RepairAction.HANDOVER, RepairAction.ASSIST, RepairAction.DECLINE)
        assertNull(RepairActions(actions = secondary).primary)
        assertEquals(RepairAction.ACCEPT_HELPER, RepairActions(actions = secondary + RepairAction.ACCEPT_HELPER).primary)
        assertEquals(RepairAction.CONFIRM, RepairActions(actions = listOf(RepairAction.CONFIRM)).primary)
    }
}
