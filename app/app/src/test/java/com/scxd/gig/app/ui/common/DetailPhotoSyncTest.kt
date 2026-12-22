package com.scxd.gig.app.ui.common

import com.scxd.gig.app.core.session.AttachmentUploadOwner
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.repository.AttachmentRepository.SubmitOutcome
import com.scxd.gig.app.data.repository.PhotoConfirmation
import com.scxd.gig.app.data.repository.PhotoTransfers
import com.scxd.gig.app.ui.debug.DebugDetailViewModel
import com.scxd.gig.app.ui.purchase.PurchaseDetailViewModel
import com.scxd.gig.app.ui.repair.RepairDetailViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 覆盖三个详情页的弱网提示、自动回读和同一条原照的并发补传。 */
class DetailPhotoSyncTest {
    private val owner = AttachmentUploadOwner("https://example.test/", 8L)
    private val record = PendingPhotoEntity(
        clientRecordId = "P1", bizType = "REPAIR", bizNo = "R1", stage = "ARRIVAL",
        shotAt = "2026-12-12T10:00:00", filePath = "photo.jpg", ownerUserId = owner.userId
    )
    private val confirmed = SubmitOutcome.Confirmed(AttachmentDto(attachmentNo = "A1"))
    private val event = PhotoConfirmation(owner, "REPAIR", "R1", "P1")

    @Test
    fun `旧页面恢复时缺少拍摄时间不能以当前时间入队`() {
        val request = CaptureRequest("到货凭证", "ARRIVED", purchaseVersion = 2)
        for (shotAt in listOf(null, "", " ")) {
            val capture = request.copy(shotAt = shotAt)
            assertNull(capture.toPhotoDraft("photo.jpg", "PURCHASE", "P1", "https://example.test/"))
        }
    }

    @Test
    fun `断网后重试成功显示确认结果且队列清空不会清掉成功提示`() {
        val feedback = PhotoFeedback()
        val queued = feedback.result(SubmitOutcome.Queued(record, "网络中断"))
        assertEquals(Tone.WARNING, queued.second)
        assertEquals(queued.first, feedback.pending(listOf(record), queued.first))
        val success = feedback.result(confirmed)
        assertEquals(Tone.SUCCESS, success.second)
        assertEquals(success.first, feedback.pending(emptyList(), success.first))
        val rejected = feedback.result(SubmitOutcome.Rejected(record, "轮次已改变"))
        assertEquals(Tone.DANGER, rejected.second)
        assertTrue(rejected.first.contains("轮次已改变"))
    }

    @Test
    fun `对应记录移除或被拒绝清理排队提示且不覆盖业务消息`() {
        val feedback = PhotoFeedback()
        val warning = feedback.result(SubmitOutcome.Queued(record, "超时")).first
        assertNull(feedback.pending(emptyList(), warning))
        assertNull(feedback.pending(listOf(record.copy(clientRecordId = "P2")), warning))
        assertNull(feedback.pending(listOf(record.copy(syncStatus = PendingPhotoEntity.STATUS_REJECTED)), warning))
        assertEquals("操作成功", feedback.pending(emptyList(), "操作成功"))
    }

    @Test
    fun `同一服务账号和原单收到确认才回读且业务忙时延后合并`() {
        val refresh = PhotoRefresh(owner, "REPAIR", "R1")
        val page = RepairDetailViewModel.UiState(loading = false)
        val another = owner.copy(userId = 9L)
        listOf(event.copy(owner = another), event.copy(owner = owner.copy(baseUrl = "https://other.test/")),
            event.copy(bizNo = "R2"), event.copy(bizType = "DEBUG")).forEach { refresh.confirm(it, owner) }
        refresh.confirm(event, another)
        assertFalse(refresh.canReload(page, owner))
        refresh.confirm(event, owner)
        refresh.confirm(event.copy(clientRecordId = "P2"), owner)
        assertFalse(refresh.canReload(page.copy(loading = true), owner))
        assertFalse(refresh.canReload(page.copy(submitting = true), owner))
        assertFalse(refresh.canReload(page.copy(uploading = true), owner))
        assertFalse(refresh.canReload(page, another))
        assertTrue(refresh.canReload(page, owner))
        refresh.loadingStarted()
        assertFalse(refresh.canReload(page, owner))
    }

    @Test
    fun `各详情页同步照片不覆盖提交状态和业务提示`() {
        fun <S : DetailPhotoPage<S>> verify(page: S) {
            val next = page.updatePhotos(records = listOf(record))
            assertTrue(next.submitting)
            assertEquals("办理中", next.message)
            assertEquals(listOf(record), next.pendingPhotos)
        }
        verify(DebugDetailViewModel.UiState(submitting = true, message = "办理中"))
        verify(PurchaseDetailViewModel.UiState(submitting = true, message = "办理中"))
        verify(RepairDetailViewModel.UiState(submitting = true, message = "办理中"))
    }

    @Test
    fun `同一记录手动重试和自动补传共享一次请求且完成后允许重新尝试`() = runBlocking {
        val transfers = PhotoTransfers()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        suspend fun send(): SubmitOutcome {
            calls++
            release.await()
            return confirmed
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) { transfers.once(owner, "P1", ::send) }
        val second = async(start = CoroutineStart.UNDISPATCHED) { transfers.once(owner, "P1", ::send) }
        release.complete(Unit)
        assertSame(confirmed, first.await())
        assertSame(confirmed, second.await())
        assertEquals(1, calls)
        transfers.once(owner, "P1", ::send)
        assertEquals(2, calls)
    }
}
