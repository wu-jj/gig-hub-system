package com.scxd.gig.app.ui.todo

import com.scxd.gig.app.data.model.TodoDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class DirectorTasksTest {
    private val todo = Json.decodeFromString<TodoDto>(
        """{"todoNo":"T1","type":"REPAIR_CONFIRM","bizType":"REPAIR","bizNo":"R1",
            "status":"PENDING","createdAt":"2026-12-09T12:00:00"}"""
    )

    @Test
    fun `主任待确认按报修日期展示且保留原单入口`() {
        val reported = "2026-12-07T08:10:00"
        val row = todo.copy(repairDispatchedAt = reported).directorRepairTask()
        assertEquals("报修日期", row.repairDateBasis)
        assertEquals(reported, row.date)
        assertEquals("R1", row.number)
        assertEquals("T1", row.todoNo)
    }

    @Test
    fun `协调协作和没有授权日期的升级或旧版待办保留生成日`() {
        val dated = todo.copy(repairDispatchedAt = "2026-12-07T08:10:00")
        for (item in listOf(todo, dated.copy(type = "REPAIR_COORDINATE"),
                dated.copy(type = "REPAIR_HELPER_APPROVAL"), dated.copy(status = "INVALID"),
                dated.copy(repairDispatchedAt = "invalid"))) {
            val row = item.directorRepairTask()
            assertEquals("待办生成日期", row.repairDateBasis)
            assertEquals(todo.createdAt, row.date)
        }
    }
}
