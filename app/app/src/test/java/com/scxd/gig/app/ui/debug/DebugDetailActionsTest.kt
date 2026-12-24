package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.DebugFeedbackDto
import com.scxd.gig.app.data.model.DebugOrderDetailDto
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugPrepRecordDto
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
        factoryId = 1, workshopId = 3,
        userId = 5,
        roles = listOf(Roles.DEBUGGER),
        permissionCodes = listOf(Perm.DEBUG_ACCEPT, Perm.DEBUG_SUBMIT, Perm.DEBUG_FEEDBACK, Perm.ATTACHMENT_UPLOAD)
    )

    private val order = DebugOrderDto(factoryId = 1, workshopId = 3, orderNo = "WO-1", status = "REWORKING", currentAssigneeId = 5,
        currentDispatchNo = 9, currentRoundNo = 2, machineCode = "M-01")
    private val round = DebugRoundDto(roundNo = 2, dispatchNo = 9, reasonType = "REWORK")
    private val rework = DebugOrderDetailDto(order = order, rounds = listOf(round))

    @Test
    fun `返工轮被派调试员可以拍产品照提交与准备反馈`() {
        val actions = computeDebugActions(rework, debugger)

        assertFalse(actions.stationPhoto)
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
    fun `新建单自定义已准备项目和原有缺项分别显示，不倒推旧记录`() {
        val old = DebugPrepRecordDto(items = "刀具")
        assertEquals(null, old.preparedSummary)
        assertEquals("未勾选", old.copy(preparedItems = emptyList()).preparedSummary)
        assertEquals("机台清扫、定制垫片", old.copy(preparedItems = listOf("机台清扫", "定制垫片")).preparedSummary)
    }

    @Test
    fun `反馈拍摄后及取消后均保留本派缺项和说明，改派或失去权限清空草稿`() {
        val form = FeedbackDraft(setOf(DebugPreparationItem.TOOLS), "缺少刀具")
        val state = DebugDetailViewModel.UiState(detail = rework, user = debugger, feedbackDraft = form)
        assertTrue(form.canSubmit)
        assertFalse(form.copy(description = " ").canSubmit)
        assertFalse(form.copy(selected = emptySet()).canSubmit)
        val photo = AttachmentDto(attachmentNo = "A", bizType = "DEBUG", bizNo = order.orderNo,
            stage = STAGE_FEEDBACK, syncStatus = "CONFIRMED", roundNo = 2, dispatchNo = 9, uploaderId = 5)
        val uploaded = rework.copy(attachments = listOf(photo))
        assertEquals(form, state.refreshed(rework, debugger).feedbackDraft)
        assertEquals(form, state.refreshed(uploaded, debugger).feedbackDraft)
        assertEquals(listOf("产品完工照"), missingDebugPhotos(uploaded))
        val first = uploaded.copy(order = order.copy(currentRoundNo = 1),
            rounds = listOf(round.copy(roundNo = 1, reasonType = "FIRST")),
            attachments = listOf(photo.copy(roundNo = 1)))
        assertEquals(listOf("工位照", "产品完工照"), missingDebugPhotos(first))
        assertEquals(null, state.refreshed(rework.copy(order = order.copy(currentDispatchNo = 10)), debugger).feedbackDraft)
        assertEquals(null, state.refreshed(rework, debugger.copy(userId = 9)).feedbackDraft)
        assertEquals(null, state.refreshed(rework, debugger.copy(permissionCodes = emptyList())).feedbackDraft)
        val pending = PendingPhotoEntity("P", "DEBUG", "WO-1", STAGE_FEEDBACK, 2, 9,
            ownerUserId = 5, shotAt = "2026-12-25T10:00:00", filePath = "photo.jpg")
        assertTrue(state.copy(pendingPhotos = listOf(pending)).feedbackPending)
        val actions = computeDebugActions(rework, debugger)
        assertTrue(actions.canRetake(pending, order))
        assertFalse(actions.canRetake(pending.copy(dispatchNo = 8), order))
        assertFalse(actions.copy(feedbackPhoto = false).canRetake(pending, order))
        assertFalse(state.copy(pendingPhotos = listOf(pending.copy(dispatchNo = 8),
            pending.copy(roundNo = 1), pending.copy(stage = STAGE_STATION))).feedbackPending)
    }

    @Test
    fun `反馈历史按本次反馈的附件编号查看现场照和补拍，不混入产品工位或其他派次照片`() {
        val original = AttachmentDto(attachmentNo = "A", syncStatus = "CONFIRMED", stage = STAGE_FEEDBACK)
        val supplement = original.copy(attachmentNo = "B", stage = STAGE_SUPPLEMENT, relatedOriginalNo = "A")
        val history = listOf(original.copy(attachmentNo = "C", dispatchNo = 5), supplement, original,
            original.copy(attachmentNo = "D", stage = STAGE_PRODUCT),
            original.copy(attachmentNo = "E", stage = STAGE_STATION),
            original.copy(attachmentNo = "F", syncStatus = "PENDING"))
        val feedback = DebugFeedbackDto(attachmentNos = listOf("A", "B", "A", "D", "E", "F"))
        assertEquals(listOf(original, supplement), feedback.photos(history))
        assertTrue(DebugFeedbackDto().photos(history).isEmpty())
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
    fun `同轮重派后仅主单当前派次本人的本单双照可以送检`() {
        val station = confirmedPhoto(STAGE_STATION)
        val product = confirmedPhoto(STAGE_PRODUCT)
        val first = rework.copy(
            order = order.copy(status = "DEBUGGING", currentRoundNo = 1),
            rounds = listOf(round.copy(roundNo = 1, dispatchNo = 8, reasonType = "FIRST")),
            attachments = listOf(
                station.copy(machineCode = "M-02"), station.copy(roundNo = 2), station.copy(uploaderId = 6),
                product.copy(dispatchNo = 8), product.copy(dispatchNo = null), product.copy(bizNo = "WO-2"),
                product.copy(uploaderId = 6)
            )
        )
        assertEquals(listOf("工位照", "产品完工照"), missingDebugPhotos(first))
        assertTrue(missingDebugPhotos(first.copy(attachments = listOf(station, product))).isEmpty())
    }

    @Test
    fun `仅不合格且具有判定和拍照权限时展示选填佐证`() {
        val actions = DebugActions(inspect = true, evidencePhoto = true)
        val draft = InspectionDraft()
        assertFalse(draft.canCaptureEvidence(actions))
        assertFalse(draft.copy(result = "QUALIFIED").canCaptureEvidence(actions))
        val failed = draft.copy(result = "UNQUALIFIED")
        assertTrue(failed.canCaptureEvidence(actions))
        assertFalse(failed.canCaptureEvidence(actions.copy(inspect = false)))
        assertFalse(failed.canCaptureEvidence(actions.copy(evidencePhoto = false, evidenceUploaded = true)))
    }

    @Test
    fun `拍照回读保留本人本轮草稿而换单换派次换轮或换人均清空`() {
        val inspector = UserVo(factoryId = 1, workshopId = 3, userId = 12, roles = listOf(Roles.INSPECTOR),
            permissionCodes = listOf(Perm.DEBUG_INSPECT, Perm.ATTACHMENT_UPLOAD))
        val waitingOrder = order.copy(status = "WAIT_INSPECT")
        val claimed = round.copy(claimedBy = 12, submittedAt = "2026-12-11T10:00:00")
        val waiting = rework.copy(order = waitingOrder, rounds = listOf(claimed))
        val draft = InspectionDraft(result = "UNQUALIFIED", remark = "复核")
            .updateRow(0, DefectDraft("直径", "25", "26"))
        val state = DebugDetailViewModel.UiState(detail = waiting, user = inspector, inspectionDraft = draft)
        val refreshed = waiting.copy(attachments = listOf(confirmedPhoto(STAGE_EVIDENCE, roundNo = 2)))
        assertEquals(draft, state.refreshed(refreshed, inspector).inspectionDraft)
        listOf(
            waiting.copy(order = waitingOrder.copy(orderNo = "WO-2")),
            waiting.copy(order = waitingOrder.copy(currentDispatchNo = 10)),
            waiting.copy(order = waitingOrder.copy(currentRoundNo = 3), rounds = listOf(claimed.copy(roundNo = 3))),
            waiting.copy(rounds = listOf(claimed.copy(claimedBy = 13))),
            waiting.copy(rounds = listOf(claimed.copy(inspectionResult = "QUALIFIED")))
        ).forEach { assertEquals(null, state.refreshed(it, inspector).inspectionDraft) }
        assertEquals(null, state.refreshed(refreshed, null).inspectionDraft)
    }

    @Test
    fun `检验佐证照仅本人领取后可上传且每轮一张`() {
        val inspector = UserVo(factoryId = 1, workshopId = 3, userId = 12, roles = listOf(Roles.INSPECTOR),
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
            factoryId = 1, workshopId = 3,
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
        assertFalse(computeDebugActions(waiting.copy(rounds = listOf(submitted.copy(dispatchNo = 8))), inspector).claim)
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
            factoryId = 1, workshopId = 3,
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

    @Test
    fun `首轮必须先拍本批工位照且离线照片仅允许继续拍摄`() {
        val first = rework.copy(
            order = order.copy(status = "DEBUGGING", currentRoundNo = 1),
            rounds = listOf(round.copy(roundNo = 1, reasonType = "FIRST"))
        )
        val local = PendingPhotoEntity("1", "DEBUG", "WO-1", STAGE_STATION, roundNo = 1,
            dispatchNo = 9, machineCode = "M-01", ownerUserId = 5, shotAt = "2026-12-11T10:00:00", filePath = "a")
        fun allowed(photo: PendingPhotoEntity) = computeDebugActions(first, debugger, listOf(photo)).productPhoto
        assertFalse(computeDebugActions(first, debugger).productPhoto)
        assertTrue(allowed(local))
        assertTrue(allowed(local.copy(syncStatus = PendingPhotoEntity.STATUS_FAILED)))
        assertFalse(allowed(local.copy(syncStatus = PendingPhotoEntity.STATUS_REJECTED)))
        assertFalse(allowed(local.copy(syncStatus = PendingPhotoEntity.STATUS_MANUAL)))
        assertFalse(allowed(local.copy(ownerUserId = 6)))
        assertFalse(allowed(local.copy(dispatchNo = 8)))
        assertFalse(allowed(local.copy(roundNo = 2)))
        assertFalse(allowed(local.copy(machineCode = "M-02")))
        assertFalse(allowed(local.copy(bizNo = "WO-2")))
        assertFalse(allowed(local.copy(stage = STAGE_PRODUCT)))
        assertEquals(listOf("工位照", "产品完工照"), missingDebugPhotos(first))
        val uploaded = first.copy(attachments = listOf(confirmedPhoto(STAGE_STATION)))
        assertTrue(computeDebugActions(uploaded, debugger).productPhoto)
        assertEquals(listOf("产品完工照"), missingDebugPhotos(uploaded))
    }

    @Test
    fun `检验必须主动选择结论且不合格不能有残缺行`() {
        val full = DefectDraft("直径", "20", "21")
        assertFalse(canSubmitInspection("", listOf(full)))
        assertTrue(canSubmitInspection("QUALIFIED", listOf(DefectDraft())))
        assertFalse(canSubmitInspection("UNQUALIFIED", emptyList()))
        assertFalse(canSubmitInspection("UNQUALIFIED", listOf(full, DefectDraft())))
        assertTrue(canSubmitInspection("UNQUALIFIED", listOf(full)))
    }

    @Test
    fun `不同工厂或车间不可办理且只有主任可派发`() {
        assertEquals(DebugActions(), computeDebugActions(rework, debugger.copy(factoryId = 2)))
        assertEquals(DebugActions(), computeDebugActions(rework, debugger.copy(workshopId = 4)))
        val director = debugger.copy(roles = listOf(Roles.WORKSHOP_DIRECTOR),
            permissionCodes = listOf(Perm.DEBUG_PUBLISH, Perm.DEBUG_REISSUE))
        val waiting = rework.copy(order = order.copy(status = "PENDING_PREP", currentDispatchNo = 0))
        assertTrue(computeDebugActions(waiting, director).publish)
        assertFalse(computeDebugActions(waiting, director.copy(roles = emptyList())).publish)
        val dispatched = rework.copy(order = order.copy(status = "PENDING_PREP"))
        assertFalse(computeDebugActions(dispatched, director).publish)
        val feedback = dispatched.copy(feedbacks = listOf(DebugFeedbackDto(handled = false)))
        assertFalse(computeDebugActions(feedback, director).publish)
        assertTrue(computeDebugActions(feedback, director).reissue)
    }

    @Test
    fun `主任可关联全部判定，检验员只能纠正本人判定，未结的当前轮不能再追加`() {
        val inspector = debugger.copy(roles = listOf(Roles.INSPECTOR), permissionCodes = listOf(Perm.DEBUG_CORRECTION))
        val director = inspector.copy(roles = listOf(Roles.WORKSHOP_DIRECTOR))
        val first = round.copy(roundNo = 1, inspectedBy = 5L, inspectionResult = "UNQUALIFIED")
        val last = round.copy(inspectedBy = 6L, inspectionResult = "QUALIFIED")
        val completed = rework.copy(order = order.copy(status = "QUALIFIED"), rounds = listOf(first, last))
        assertEquals(listOf(first, last), completed.correctableRounds(director))
        assertEquals(listOf(first), completed.correctableRounds(inspector))
        assertFalse(computeDebugActions(completed, inspector.copy(userId = 7L)).correction)
        assertTrue(computeDebugActions(completed, inspector).correction)
        assertFalse(computeDebugActions(rework.copy(rounds = listOf(first, round)), inspector).correction)
    }

    @Test
    fun `待检仅原调试员能补拍作业照且领取人与旁观检验员均不可补拍`() {
        val station = confirmedPhoto(STAGE_STATION).copy(attachmentNo = "A")
        val product = confirmedPhoto(STAGE_PRODUCT).copy(attachmentNo = "B")
        val waiting = rework.copy(
            order = order.copy(currentRoundNo = 1, status = "WAIT_INSPECT"),
            rounds = listOf(round.copy(roundNo = 1, reasonType = "FIRST", claimedBy = 12, submittedAt = "已送检")),
            attachments = listOf(station, product, station.copy(stage = STAGE_FEEDBACK),
                station.copy(stage = STAGE_EVIDENCE, uploaderId = 12))
        )
        val inspector = debugger.copy(userId = 12, roles = listOf(Roles.INSPECTOR))
        assertFalse(computeDebugActions(waiting, inspector).supplement)
        assertFalse(computeDebugActions(waiting, inspector.copy(userId = 13)).supplement)
        assertEquals(listOf(station, product), computeDebugActions(waiting, debugger).supplementOriginals)
        for (status in listOf("QUALIFIED", "VOIDED", "PENDING_PREP")) {
            assertFalse(computeDebugActions(waiting.copy(order = order.copy(status = status, currentRoundNo = 1)), debugger).supplement)
        }
    }

    @Test
    fun `补拍只列出本单本派本轮本人已确认的有效原照`() {
        val product = confirmedPhoto(STAGE_PRODUCT, 2).copy(attachmentNo = "A")
        val feedback = product.copy(attachmentNo = "B", stage = STAGE_FEEDBACK)
        val detail = rework.copy(attachments = listOf(
            product, feedback, product.copy(dispatchNo = 8), product.copy(roundNo = 1),
            product.copy(bizNo = "WO-2"), product.copy(bizType = "REPAIR"), product.copy(uploaderId = 6),
            product.copy(stage = STAGE_STATION, machineCode = order.machineCode), product.copy(stage = STAGE_EVIDENCE),
            product.copy(stage = STAGE_SUPPLEMENT), product.copy(syncStatus = "PENDING"), product.copy(attachmentNo = " ")
        ))
        assertEquals(listOf(product, feedback), computeDebugActions(detail, debugger).supplementOriginals)
        val waiting = detail.copy(order = order.copy(status = "WAIT_ACCEPT"))
        assertEquals(listOf(feedback), computeDebugActions(waiting, debugger).supplementOriginals)
        // 只有上传权限时，不能借补拍入口绕过现场反馈权限。
        val uploadOnly = debugger.copy(permissionCodes = listOf(Perm.ATTACHMENT_UPLOAD))
        assertFalse(computeDebugActions(waiting, uploadOnly).feedbackPhoto)
        assertFalse(computeDebugActions(waiting, uploadOnly).supplement)
        assertEquals(listOf(product), computeDebugActions(detail, uploadOnly).supplementOriginals)
        assertFalse(computeDebugActions(detail, debugger.copy(permissionCodes = emptyList())).supplement)
        assertFalse(computeDebugActions(detail, debugger.copy(workshopId = 4)).supplement)
        assertFalse(computeDebugActions(detail, debugger.copy(roles = listOf(Roles.INSPECTOR))).supplement)
    }

    private fun confirmedPhoto(stage: String, roundNo: Int? = 1, dispatchNo: Int? = 9) =
        AttachmentDto(bizType = "DEBUG", bizNo = order.orderNo, uploaderId = 5L,
            machineCode = if (stage == STAGE_STATION) order.machineCode else null,
            stage = stage, roundNo = roundNo, dispatchNo = dispatchNo, syncStatus = "CONFIRMED")
}
