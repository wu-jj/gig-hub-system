package com.scxd.gig.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerOrderListModeTest {
    @Test
    fun `待接列表仅显示待接筛选按钮`() {
        val inbox = WorkerOrderListMode.INBOX
        assertEquals("WAIT_ACCEPT", inbox.initialStatus)
        assertTrue(inbox.allowsStatus("WAIT_ACCEPT"))
        assertFalse(inbox.allowsStatus(null))
        assertFalse(inbox.allowsStatus("DEBUGGING"))
        assertFalse(inbox.excludeWaitAccept)
    }

    @Test
    fun `个人列表全部和具体状态都排除待接`() {
        val assigned = WorkerOrderListMode.ASSIGNED
        assertNull(assigned.initialStatus)
        assertTrue(assigned.allowsStatus(null))
        assertTrue(assigned.allowsStatus("DEBUGGING"))
        assertTrue(assigned.allowsStatus("REPAIRING"))
        assertFalse(assigned.allowsStatus("WAIT_ACCEPT"))
        assertTrue(assigned.excludeWaitAccept)
    }
}
