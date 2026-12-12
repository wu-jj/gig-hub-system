package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.core.util.PendingRequestIds
import com.scxd.gig.app.data.model.DebugDefectRequest
import com.scxd.gig.app.data.model.DebugInspectRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 核对实际序列化的派发与重派请求，避免只校验了页面而漏传准备记录。 */
class DebugPreparationTest {
    private val form = DebugDispatchForm(
        DebugPreparationItem.entries.reversed().toSet(), "DESIGNATED", 7L, " 已补齐刀具 ", " "
    )
    private val expected = listOf("机台清扫", "机台可作业", "刀具", "夹具", "其他物品")

    @Test
    fun `任意缺一项均不能派发或重派`() {
        assertNull(emptySet<DebugPreparationItem>().confirmedItems())
        DebugPreparationItem.entries.forEach { item ->
            val incomplete = form.copy(readyItems = form.readyItems - item)
            assertNull(incomplete.publishRequest("D1", 2))
            assertNull(incomplete.reissueRequest("D1", 2, "F1"))
        }
    }

    @Test
    fun `首次派发和反馈重派都按固定顺序提交实际五项`() {
        val publish = requireNotNull(form.copy(description = " ").publishRequest("D1", 2))
        val reissue = requireNotNull(form.copy(assignType = "RANDOM").reissueRequest("D1", 3, "F1"))
        listOf(Json.encodeToString(publish), Json.encodeToString(reissue)).forEach { body ->
            val items = Json.parseToJsonElement(body).jsonObject.getValue("preparationItems").jsonArray
            assertEquals(expected, items.map { it.jsonPrimitive.content })
        }
        assertEquals(7L, publish.assigneeId)
        assertNull(publish.preparationDescription)
        assertNull(reissue.assigneeId)
        assertEquals("F1", reissue.feedbackNo)
        assertEquals("已补齐刀具", reissue.resolutionDescription)
        assertNull(form.copy(description = " ").reissueRequest("D1", 3, "F1"))
        assertNull(form.reissueRequest("D1", 3, " "))
    }

    @Test
    fun `同意图重试复用标识且修改反馈人员或检验结果不串用`() {
        val ids = PendingRequestIds<Any>()
        val request = requireNotNull(form.reissueRequest("D1", 3, "F1"))
        val first = ids.forCommand(request)
        val retry = form.copy(description = "已补齐刀具", remark = null)
        assertEquals(first, ids.forCommand(requireNotNull(retry.reissueRequest("D1", 3, "F1"))))
        assertNotEquals(first, ids.forCommand(request.copy(assigneeId = 8L)))
        assertNotEquals(first, ids.forCommand(request.copy(feedbackNo = "F2")))
        assertNotEquals(first, ids.forCommand(request.copy(businessVersion = 4)))
        assertNotEquals(first, ids.forCommand(request.copy(preparationItems = expected.dropLast(1))))

        val defect = DebugDefectRequest("直径", "20", "21")
        val inspect = DebugInspectRequest("", "D1", 1, 4, "UNQUALIFIED", listOf(defect))
        val id = ids.forCommand(inspect)
        assertEquals(id, ids.forCommand(inspect.copy()))
        assertNotEquals(id, ids.forCommand(inspect.copy(result = "QUALIFIED", defects = emptyList())))
        assertNotEquals(id, ids.forCommand(inspect.copy(defects = listOf(defect.copy(measured = "22")))))
        ids.clear()
        assertNotEquals(id, ids.forCommand(inspect))
    }
}
