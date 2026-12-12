package com.scxd.gig.app.ui.message

import com.scxd.gig.app.data.model.MessageQueryBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageFiltersTest {

    @Test
    fun sameDayIncludesBothBoundariesAndCombinesTypeWithUnread() {
        val filters = MessageFilters.parse("DEBUG_DISPATCH", " 2024-02-29 ", "2024-02-29").getOrThrow()
        assertEquals(
            MessageQueryBody(
                type = "DEBUG_DISPATCH",
                read = false,
                createdFrom = "2024-02-29T00:00:00",
                createdTo = "2024-02-29T23:59:59"
            ),
            filters.toQuery(unreadOnly = true)
        )
    }

    @Test
    fun acceptsAnEndDateWithoutAStartDate() {
        val query = MessageFilters.parse(null, "", "2026-12-11").getOrThrow().toQuery(unreadOnly = false)

        assertNull(query.read)
        assertNull(query.createdFrom)
        assertEquals("2026-12-11T23:59:59", query.createdTo)
    }

    @Test
    fun blankDatesOmitFilters() {
        val query = MessageFilters.parse(null, " ", "").getOrThrow().toQuery(unreadOnly = false)

        assertEquals(MessageQueryBody(), query)
    }

    @Test
    fun invalidCalendarDateAndWrongFormatAreRejected() {
        assertTrue(MessageFilters.parse(null, "2026-02-29", "").isFailure)
        assertTrue(MessageFilters.parse(null, "", "2026-2-3").isFailure)
    }

    @Test
    fun reversedDatesAreRejected() {
        val error = MessageFilters.parse(null, "2026-12-31", "2026-12-11").exceptionOrNull()

        assertEquals("结束日期不能早于开始日期", error?.message)
    }
}
