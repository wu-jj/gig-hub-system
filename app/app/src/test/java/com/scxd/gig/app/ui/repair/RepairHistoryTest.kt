package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.AuditDto
import com.scxd.gig.app.data.model.RepairExceptionDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepairHistoryTest {
    private val detail = Json.decodeFromString<RepairOrderDetailDto>(
        """{"order":{"currentRoundNo":2,"currentAssignmentId":8,"assigneeId":5},
            "assignments":[
            {"id":8,"roundNo":2,"assignmentNo":2,"participantRole":"MAIN","employeeId":5,
             "receiptStatus":"ACCEPTED","respondedAt":"2026-12-31T18:30:00","status":"ACTIVE"},
            {"id":9,"roundNo":2,"assignmentNo":3,"participantRole":"HELPER","employeeId":7,
             "receiptStatus":"PENDING","assignedAt":"2026-12-31T19:00:00","status":"PENDING","scheduleId":12,
             "shift":{"shiftType":"NIGHT","startAt":"2026-12-31T20:00:00","endAt":"2027-01-01T08:00:00",
             "substituted":true}}]}"""
    )
    private val main = detail.assignments.first()
    private val helper = detail.assignments.last()

    @Test
    fun `协作看自己的未回应与夜班领导看到主修回执而非我的回执`() {
        assertEquals(main, detail.focusAssignment(5))
        assertEquals(helper, detail.focusAssignment(7))
        assertEquals("我的回执", helper.receiptTitle(7))
        assertEquals("未回应 · 2026-12-31 19:00:00 派出", helper.receiptSummary)
        val shift = requireNotNull(helper.shift)
        assertTrue(shift.substituted)
        assertEquals("夜班", shiftTypeLabel(shift.shiftType))
        assertEquals("2026-12-31 20:00:00", TimeUtil.display(shift.startAt))
        assertEquals("2027-01-01 08:00:00", TimeUtil.display(shift.endAt))
        val leaderView = requireNotNull(detail.focusAssignment(12))
        assertEquals("主修回执", leaderView.receiptTitle(12))
        assertEquals("已收到并承接 · 2026-12-31 18:30:00", leaderView.receiptSummary)
        assertNull(leaderView.shift)
    }

    @Test
    fun `交接后不复用已结束协作与上一轮的回执或代办流水`() {
        val proxy = AuditDto(action = "PROXY_START", targetRecord = "8", operatorId = 12)
        val changed = detail.copy(
            assignments = listOf(main.copy(roundNo = 1), helper.copy(status = "ENDED")),
            events = listOf(proxy, proxy.copy(targetRecord = "1"), proxy.copy(action = "START"))
        )
        assertNull(changed.focusAssignment(7))
        assertEquals(listOf(proxy), changed.proxyEvents(main))
        assertTrue(changed.proxyEvents(helper).isEmpty())
    }

    @Test
    fun `首次承接后拒接按原批次保留两个时间`() {
        val issue = RepairExceptionDto("EX1", assignmentId = 8, exceptionType = "DECLINE",
            reportedAt = "2026-12-31T19:20:00", status = "OPEN")
        val declined = detail.copy(exceptions = listOf(issue))
        assertEquals("2026-12-31T19:20:00", declined.laterDecline(main))
        assertNull(declined.laterDecline(helper))
        assertEquals("已收到，无法承接 · 2026-12-31 19:20:00",
            helper.copy(receiptStatus = "DECLINED", respondedAt = issue.reportedAt, status = "ENDED").receiptSummary)
    }

    @Test
    fun `审批未通过与人员变动失效均不显示未回应`() {
        assertEquals("待审批，尚未派出", helper.copy(status = "WAIT_APPROVAL").receiptSummary)
        assertEquals("审批驳回，未派出", helper.copy(status = "ENDED", endReason = "REJECT_HELPER").receiptSummary)
        assertEquals("人员变动，申请已失效", helper.copy(status = "ENDED", endReason = "HELPER_INVALID").receiptSummary)
    }
}
