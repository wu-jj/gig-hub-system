package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.DebugFeedbackDto
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugRoundDto
import com.scxd.gig.app.data.model.UserVo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugDetailActionsTest {

    @Test
    fun `返工回到作业且作废单不误标完成`() {
        assertEquals(0, debugStep("PENDING_PREP"))
        assertEquals(1, debugStep("WAIT_ACCEPT"))
        assertEquals(3, debugStep("DEBUGGING"))
        assertEquals(3, debugStep("REWORKING"))
        assertEquals(4, debugStep("WAIT_INSPECT"))
        assertEquals(5, debugStep("QUALIFIED"))
        assertEquals(-1, debugStep("VOIDED"))
        assertEquals(-1, debugStep(null))
    }

    @Test
    fun `跨车间工单不借用本人所在车间名称`() {
        val location = OrderLocation(1L, 3L, "甲厂", "一车间")
        assertEquals("一车间", location.workshopLabel(3L))
        assertEquals("#4", location.workshopLabel(4L))
        assertEquals("#2", location.factoryLabel(2L))
    }

    @Test
    fun `不合格尺寸每条均要求名称标准值和实测值`() {
        val full = DefectDraft("直径", "20", "21")
        assertTrue(full.complete)
        assertFalse(full.copy(dimensionName = "").complete)
        assertFalse(full.copy(standard = " ").complete)
        assertFalse(full.copy(measured = "").complete)
    }

    private val debugger = UserVo(
        userId = 5,
        roles = listOf(Roles.DEBUGGER),
        permissionCodes = listOf(Perm.DEBUG_ACCEPT, Perm.DEBUG_SUBMIT, Perm.DEBUG_FEEDBACK, Perm.ATTACHMENT_UPLOAD)
    )

    private val order = DebugOrderDto(status = "REWORKING", currentAssigneeId = 5,
        currentDispatchNo = 9, currentRoundNo = 2, machineCode = "M-01")
    private val round = DebugRoundDto(roundNo = 2, dispatchNo = 9, reasonType = "REWORK")
    private val rework = DebugOrderDetailDto(order = order, rounds = listOf(round))

    @Test
    fun `返工轮被派调试员可以拍产品照提交与准备反馈`() {
        val actions = computeDebugActions(rework, debugger)

        assertTrue(actions.productPhoto)
        assertTrue(actions.submit)
        assertTrue(actions.feedback)
        assertTrue(actions.feedbackPhoto)
        assertFalse(actions.accept)
        assertFalse(computeDebugActions(rework, debugger.copy(userId = 6)).productPhoto)
        assertFalse(computeDebugActions(rework, debugger.copy(roles = emptyList())).submit)
        assertFalse(computeDebugActions(rework, debugger.copy(permissionCodes = listOf(Perm.DEBUG_SUBMIT))).productPhoto)
    }

    @Test
    fun `待接单允许反馈但不能提交或拍产品工位照`() {
        val waiting = rework.copy(order = order.copy(status = "WAIT_ACCEPT"))
        val actions = computeDebugActions(waiting, debugger)

        assertTrue(actions.accept)
        assertTrue(actions.feedback)
        assertTrue(actions.feedbackPhoto)
        assertFalse(actions.submit)
        assertFalse(actions.productPhoto)
        assertFalse(actions.stationPhoto)
    }

    @Test
    fun `返工只承认本轮已确认产品照并沿用工位要求`() {
        val oldProduct = confirmedPhoto(STAGE_PRODUCT, roundNo = 1)
        val localProduct = confirmedPhoto(STAGE_PRODUCT, roundNo = 2).copy(syncStatus = "PENDING")

        assertEquals(listOf("产品完工照"), missingDebugPhotos(rework.copy(attachments = listOf(oldProduct, localProduct))))
        assertTrue(missingDebugPhotos(rework.copy(attachments = listOf(confirmedPhoto(STAGE_PRODUCT, roundNo = 2)))).isEmpty())
    }

    @Test
    fun `首次执行轮只接受当前派发批次工位照`() {
        val first = rework.copy(
            order = order.copy(status = "DEBUGGING", currentRoundNo = 1),
            rounds = listOf(round.copy(roundNo = 1, reasonType = "FIRST")),
            attachments = listOf(confirmedPhoto(STAGE_PRODUCT, roundNo = 1), confirmedPhoto(STAGE_STATION, dispatchNo = 8))
        )

        assertEquals(listOf("工位照"), missingDebugPhotos(first))
        val currentStation = confirmedPhoto(STAGE_STATION, dispatchNo = 9)
        assertTrue(missingDebugPhotos(first.copy(attachments = first.attachments + currentStation)).isEmpty())
    }

    @Test
    fun `检验佐证照仅本人领取后可上传且每轮一张`() {
        val inspector = UserVo(userId = 12, roles = listOf(Roles.INSPECTOR),
            permissionCodes = listOf(Perm.ATTACHMENT_UPLOAD))
        val waiting = rework.copy(
            order = order.copy(status = "WAIT_INSPECT"),
            rounds = listOf(round.copy(claimedBy = 12, submittedAt = "2026-12-11T10:00:00"))
        )

        assertTrue(computeDebugActions(waiting, inspector).evidencePhoto)
        assertFalse(computeDebugActions(waiting, inspector.copy(userId = 13)).evidencePhoto)
        assertFalse(computeDebugActions(waiting, null).evidencePhoto)
        assertFalse(computeDebugActions(
            waiting.copy(attachments = listOf(confirmedPhoto(STAGE_EVIDENCE, roundNo = 2))),
            inspector
        ).evidencePhoto)
    }

    @Test
    fun `检验员只能领取当前已送检且尚无人领取的轮次`() {
        val inspector = UserVo(
            userId = 12,
            roles = listOf(Roles.INSPECTOR),
            permissionCodes = listOf(Perm.DEBUG_CLAIM, Perm.DEBUG_INSPECT)
        )
        val submitted = round.copy(submittedAt = "2026-12-11T10:00:00")
        val waiting = rework.copy(order = order.copy(status = "WAIT_INSPECT"), rounds = listOf(submitted))

        assertTrue(computeDebugActions(waiting, inspector).claim)
        assertFalse(computeDebugActions(waiting, inspector).inspect)
        assertFalse(computeDebugActions(waiting, inspector.copy(roles = listOf(Roles.DEBUGGER))).claim)
        assertFalse(computeDebugActions(waiting.copy(rounds = listOf(round)), inspector).claim)
        assertFalse(computeDebugActions(waiting.copy(rounds = listOf(submitted.copy(roundNo = 1))), inspector).claim)

        val mine = waiting.copy(rounds = listOf(submitted.copy(claimedBy = inspector.userId)))
        assertFalse(computeDebugActions(mine, inspector).claim)
        assertTrue(computeDebugActions(mine, inspector).inspect)
        assertFalse(computeDebugActions(mine, inspector.copy(userId = 13)).inspect)
        assertFalse(computeDebugActions(mine.copy(order = order.copy(status = "QUALIFIED")), inspector).inspect)
    }

    @Test
    fun `处理反馈重派仅在待准备且有未处理反馈时出现`() {
        val director = UserVo(
            userId = 8,
            roles = listOf(Roles.WORKSHOP_DIRECTOR),
            permissionCodes = listOf(Perm.DEBUG_REISSUE)
        )
        val feedback = DebugFeedbackDto(feedbackNo = "F-1", handled = false)
        val waiting = rework.copy(order = order.copy(status = "PENDING_PREP"), feedbacks = listOf(feedback))

        assertTrue(computeDebugActions(waiting, director).reissue)
        assertFalse(computeDebugActions(waiting.copy(order = order), director).reissue)
        assertFalse(computeDebugActions(waiting.copy(feedbacks = listOf(feedback.copy(handled = true))), director).reissue)
    }

    private fun confirmedPhoto(stage: String, roundNo: Int? = null, dispatchNo: Int? = null) =
        AttachmentDto(bizType = "DEBUG", stage = stage, roundNo = roundNo, dispatchNo = dispatchNo, syncStatus = "CONFIRMED")
}
