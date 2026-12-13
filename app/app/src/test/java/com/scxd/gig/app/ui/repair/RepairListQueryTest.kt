package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.ui.common.WorkerOrderListMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepairListQueryTest {
    @Test
    fun inboxDoesNotExcludeInvitationsOnOrdersAlreadyInProgress() {
        val query = repairQuery(WorkerOrderListMode.INBOX, true, "WAIT_ACCEPT", "机台")
        assertEquals("INBOX", query.personalScope)
        assertEquals("机台", query.keyword)
        assertNull(query.assigneeId)
        assertNull(query.status)
    }

    @Test
    fun acceptedHelpersRemainVisibleWhenMainAssigneeChanges() {
        val query = repairQuery(WorkerOrderListMode.ASSIGNED, true, null, null)
        assertEquals("ASSIGNED", query.personalScope)
        assertNull(query.excludeWaitAccept)
        assertNull(query.assigneeId)
        assertNull(query.status)
    }

    @Test
    fun generalListPreservesExplicitOrderStatusAndMineSwitch() {
        val mine = repairQuery(WorkerOrderListMode.GENERAL, true, "REPAIRING", null)
        assertEquals("GENERAL", mine.personalScope)
        assertEquals("REPAIRING", mine.status)
        assertNull(repairQuery(WorkerOrderListMode.GENERAL, false, null, null).personalScope)
    }
}
