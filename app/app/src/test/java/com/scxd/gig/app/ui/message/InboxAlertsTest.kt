package com.scxd.gig.app.ui.message

import android.app.NotificationManager
import android.media.AudioManager
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.TodoDto
import com.scxd.gig.app.data.repository.InboxSnapshot
import com.scxd.gig.app.data.repository.awaitingReceipt
import com.scxd.gig.app.data.repository.PendingKey
import com.scxd.gig.app.data.repository.missingChecks
import com.scxd.gig.app.data.repository.latestInboxBatch
import kotlinx.coroutines.runBlocking
import com.scxd.gig.app.data.repository.withChecks
import com.scxd.gig.app.data.model.TodoQueryBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxAlertsTest {
    private val repair = TodoDto("TD-1", 5, "REPAIR_ACCEPT", "REPAIR", "R1", "PENDING", "08:00")
    private val dispatch = MessageDto("M1", type = "REPAIR_DISPATCH", bizNo = "R1", createdAt = "08:00")
    private val reminder = dispatch.copy(messageNo = "M2", type = "REPAIR_RECEIPT_REMINDER", createdAt = "08:15")

    private fun snapshot(task: TodoDto? = repair, message: MessageDto? = dispatch): InboxSnapshot {
        val pending = listOfNotNull(task).filter { it.status == "PENDING" }
        val receipts = pending.filter { it.awaitingReceipt }
        return InboxSnapshot(PageResult(pending), PageResult(listOfNotNull(message)), receipts.size.toLong(), receipts)
    }

    @Test
    fun sameSecondAcrossPagesDoesNotRingAgainWhenOlderRowBecomesVisible() = runBlocking {
        val rows = (21 downTo 1).map { repair.copy(todoNo = "TD-$it", bizNo = "R$it") }
        val merged = latestInboxBatch(TodoDto::createdAt, TodoDto::todoNo) { number ->
            PageResult(rows.chunked(20)[number - 1], totalElements = 21, totalPages = 2, last = number == 2)
        }
        assertEquals(21, merged?.content?.size)
        val history = InboxHistory().advance(InboxSnapshot(todos = merged, receiptCount = 21))
        assertNull(history.alert(snapshot(rows.last(), null)))
        assertEquals("R22", history.alert(snapshot(repair.copy(todoNo = "TD-22", bizNo = "R22"), null))?.task?.bizNo)
    }

    @Test
    fun firstSyncCombinesDispatchAndTaskAndDoesNotRepeat() {
        val start = InboxHistory()
        val data = snapshot()
        assertEquals(repair, start.alert(data)?.task)
        val known = start.advance(data)
        assertNull(known.alert(data))
        assertEquals(known, known.advance(data))
        assertNull(start.alert(snapshot(null, dispatch.copy(type = "DEBUG_RESULT_COPY"))))
    }

    @Test
    fun markingReadDoesNotAcknowledgeAndServerReminderOnlySoundsOnce() {
        val known = InboxHistory().advance(snapshot())
        val read = snapshot(message = dispatch.copy(readAt = "08:01"))
        assertEquals(1L, read.receiptCount)
        assertNull(known.alert(read))
        val data = snapshot(message = reminder)
        assertEquals(repair, known.advance(read).alert(data)?.task)
        assertNull(known.advance(data).alert(data))
    }

    @Test
    fun acceptedReassignedAndInvalidTasksDoNotResurrectHistoricalReminders() {
        val known = InboxHistory().advance(snapshot())
        for (task in listOf(null, repair.copy(status = "DONE"), repair.copy(status = "INVALID"),
            repair.copy(closedAt = "08:03"))) {
            assertNull(known.alert(snapshot(task, reminder)))
            assertNull(known.alert(snapshot(task, dispatch.copy(messageNo = "M3"))))
        }
        val reassigned = snapshot(repair.copy(todoNo = "TD-2", createdAt = "08:25"))
        assertNull(known.advance(reassigned).alert(reassigned.copy(messages = PageResult(listOf(reminder)))))
    }

    @Test
    fun connectivityFailurePreservesProgressAndPendingReminderIsCheckedOnRecovery() {
        val known = InboxHistory().advance(snapshot())
        assertEquals(known, known.advance(InboxSnapshot()))
        val failed = InboxSnapshot(messages = PageResult(listOf(reminder)))
        assertNull(known.alert(failed))
        assertEquals(known, known.advance(failed))
        assertEquals(repair, known.advance(failed).alert(snapshot(message = reminder))?.task)
    }

    @Test
    fun equalSecondDifferentNumbersAreNewButOlderRowsExposedByClosureAreNot() {
        val known = InboxHistory().advance(snapshot())
        val debug = repair.copy(todoNo = "TD-2", type = "DEBUG_ACCEPT", bizType = "DEBUG", bizNo = "D1")
        val data = snapshot(debug)
        assertTrue(debug.awaitingReceipt)
        assertEquals(debug, known.alert(data)?.task)
        assertNull(known.advance(data).alert(snapshot()))
        assertNull(known.alert(snapshot(debug.copy(createdAt = "07:59"))))
    }

    @Test
    fun ordinaryTasksAndMessagesAreNotReceiptsAndUseIndependentProgress() {
        val known = InboxHistory().advance(snapshot(null, null))
        val task = repair.copy(type = "REPAIR_COORDINATE")
        val message = dispatch.copy(type = "REPAIR_ESCALATE")
        assertFalse(task.awaitingReceipt)
        assertEquals(task, known.alert(snapshot(task, null))?.task)
        val data = InboxSnapshot(messages = PageResult(listOf(message)))
        assertEquals(InboxAlert("有新的站内消息", message = message), known.alert(data, checkTodos = false))
        assertNull(known.advance(data).alert(data))
    }

    @Test
    fun serviceAndAccountIsolateProgress() {
        assertNotEquals(inboxKey("https://one/", 5), inboxKey("https://one/", 6))
        assertNotEquals(inboxKey("https://one/", 5), inboxKey("https://two/", 5))
        assertEquals(inboxKey("https://one/", 5), inboxKey("https://one/", 5))
    }

    @Test
    fun silentAndDoNotDisturbOnlyShowBanner() {
        val all = NotificationManager.INTERRUPTION_FILTER_ALL
        assertEquals(InboxSignals(false, false), inboxSignals(AudioManager.RINGER_MODE_SILENT, all))
        assertEquals(InboxSignals(false, false),
            inboxSignals(AudioManager.RINGER_MODE_NORMAL, NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertEquals(InboxSignals(false, true), inboxSignals(AudioManager.RINGER_MODE_VIBRATE, all))
        assertEquals(InboxSignals(true, true), inboxSignals(AudioManager.RINGER_MODE_NORMAL, all))
    }

    @Test
    fun sameWorkerAndOrderReuseTodoButNewDispatchNumberAlertsExactlyOnce() {
        val known = InboxHistory().advance(snapshot()).advance(snapshot(null, null))
        val invited = dispatch.copy(messageNo = "M3", createdAt = "08:30")
        val data = snapshot(message = invited).copy(messages = PageResult(listOf(reminder, invited, dispatch)))
        assertEquals(InboxAlert("有新工单待接单", repair), known.alert(data))
        val updated = known.advance(data)
        assertNull(updated.alert(data))
        assertNull(updated.alert(snapshot(message = reminder)))
        assertNull(known.alert(snapshot(null, invited)))
        val debug = repair.copy(type = "DEBUG_ACCEPT", bizType = "DEBUG")
        assertEquals(debug, known.alert(snapshot(debug, invited.copy(type = "DEBUG_DISPATCH")))?.task)
        assertNull(known.alert(snapshot(debug, invited)))
    }

    @Test
    fun onlyMissingNewReceiptsOrActiveBannerRequireExactLookupAcrossPages() {
        val twenty = (1..20).map { repair.copy(todoNo = "TD-X$it", bizNo = "OTHER$it") }
        val multi = InboxSnapshot(
            todos = PageResult(twenty, totalElements = 21, last = false),
            messages = PageResult(listOf(reminder, reminder.copy(messageNo = "M3"), dispatch)),
            receipts = twenty,
            receiptCount = 21
        )
        val known = InboxHistory().advance(multi.copy(messages = PageResult(listOf(dispatch))))
        val key = PendingKey("REPAIR_ACCEPT", "R1")
        assertEquals(setOf(key), multi.missingChecks(null, known::isNewReceipt))
        assertEquals(TodoQueryBody(type = "REPAIR_ACCEPT", bizNo = "R1", status = "PENDING"), key.query())
        val failed = multi.withChecks(key, mapOf(key to null))
        assertFalse(failed.activeClosed)
        assertFalse(failed.receiptsVerified)
        assertEquals(known, known.advance(failed))
        val found = multi.withChecks(key, mapOf(key to PageResult(listOf(repair))))
        assertFalse(found.activeClosed)
        assertTrue(found.receiptsVerified)
        assertTrue(found.missingChecks(null, known::isNewReceipt).isEmpty())
        assertEquals(InboxAlert("维修工单仍待接单", repair), known.alert(found))
        val updated = known.advance(found)
        assertTrue(multi.missingChecks(null, updated::isNewReceipt).isEmpty())
        assertEquals(setOf(key), multi.missingChecks(key, updated::isNewReceipt))
        assertTrue(snapshot(null, reminder).missingChecks(key, known::isNewReceipt).isEmpty())
        val closed = multi.withChecks(key, mapOf(key to PageResult()))
        assertTrue(closed.activeClosed)
        assertNull(known.alert(closed))
        assertTrue(snapshot(null, reminder).withChecks(key, emptyMap()).activeClosed)
        assertFalse(InboxSnapshot().withChecks(key, emptyMap()).activeClosed)
    }

    @Test
    fun failedTargetLookupKeepsReceiptProgressButAllowsOrdinaryMessages() {
        val known = InboxHistory().advance(snapshot())
        val ordinary = dispatch.copy(messageNo = "M4", type = "REPAIR_ESCALATE", createdAt = "08:40")
        val failed = snapshot(null, reminder).copy(
            receiptsVerified = false, messages = PageResult(listOf(ordinary, reminder))
        )
        assertEquals(InboxAlert("有新的站内消息", message = ordinary), known.alert(failed))
        val updated = known.advance(failed)
        assertNull(updated.alert(failed))
        assertEquals(known.receiptMessages, updated.receiptMessages)
        assertEquals(repair, updated.alert(snapshot(message = reminder))?.task)
        assertNull(updated.alert(snapshot(null, reminder)))
        val oldReminder = known.advance(snapshot(message = reminder))
        assertEquals(InboxAlert("有新的站内消息", message = ordinary), oldReminder.alert(failed.copy(todos = null)))
    }

    @Test
    fun `单条新消息携带原单，多条汇总不标读，催办优先`() {
        val known = InboxHistory().advance(snapshot())
        val first = MessageDto("M3", bizType = "PURCHASE", bizNo = "P1", createdAt = "08:20")
        val second = first.copy(messageNo = "M4", bizNo = "P2")
        val many = snapshot(null, first).copy(messages = PageResult(listOf(first, second)))
        assertEquals(InboxAlert("有新的站内消息"), known.alert(many))
        assertEquals(first, known.advance(snapshot(null, second)).alert(many)?.message)
        val mixed = snapshot().copy(messages = PageResult(listOf(first, reminder)))
        assertEquals(InboxAlert("维修工单仍待接单", repair), known.alert(mixed))
    }

    @Test
    fun `已读和详情分别授权，无单号或未知业务只提示`() {
        val reader = UserVo(userId = 5L, permissionCodes = listOf(Perm.MESSAGE_READ))
        assertEquals("M1", dispatch.readTarget(reader))
        assertNull(dispatch.copy(readAt = "08:30").readTarget(reader))
        assertNull(dispatch.copy(messageNo = " ").readTarget(reader))
        assertEquals("该消息未关联单据", messageOpenHint(reader, "REPAIR", " "))
        assertEquals("暂不支持打开该类单据", messageOpenHint(reader, "OTHER", "1"))
        for ((type, permission) in mapOf("DEBUG" to Perm.DEBUG_DETAIL,
            "REPAIR" to Perm.REPAIR_DETAIL, "PURCHASE" to Perm.PURCHASE_DETAIL)) {
            val viewer = reader.copy(permissionCodes = listOf(permission))
            assertNull(dispatch.readTarget(viewer))
            assertNull(messageOpenHint(viewer, type, "1"))
            assertEquals("没有权限查看该消息关联的单据", messageOpenHint(reader, type, "1"))
        }
    }
}
