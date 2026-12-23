package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.util.PendingRequestIds
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserVo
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
    @Test
    fun `派发和重派仅保留本厂本车间启用调试员`() {
        val user = UserVo(factoryId = 1, workshopId = 2)
        val valid = UserAccountDto(id = 7, enabled = true, roles = listOf(Roles.DEBUGGER),
            factoryId = 1, workshopId = 2)
        val candidates = listOf(valid, valid.copy(enabled = false), valid.copy(factoryId = 3),
            valid.copy(workshopId = 4), valid.copy(roles = listOf(Roles.INSPECTOR)), valid.copy(id = null))
        assertEquals(listOf(valid), candidates.debugCandidates(user))
    }

    private val form = DebugDispatchForm(
        DebugPreparationItem.entries.reversed().toSet(), "DESIGNATED", 7L, " 已补齐刀具 ", " "
    )
    private val expected = listOf("机台清扫", "机台可作业", "刀具", "夹具", "其他物品")

    @Test
    fun `未指定人员或未知分配方式不能提交，主动选随机不带旧人`() {
        for (invalid in listOf(form.copy(assigneeId = null), form.copy(assignType = "UNKNOWN"))) {
            assertNull(invalid.publishRequest("D1", 2))
            assertNull(invalid.reissueRequest("D1", 3, "F1"))
        }
        assertNull(requireNotNull(form.copy(assignType = "RANDOM").publishRequest("D1", 2)).assigneeId)
    }

    @Test
    fun `遍历五项勾选组合，前四项齐备才能派发或重派并且仅提交实勾项目`() {
        val options = DebugPreparationItem.entries
        for (mask in 0 until (1 shl options.size)) {
            val selected = options.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.toSet()
            val current = form.copy(readyItems = selected)
            val publish = current.publishRequest("D1", 2)
            val reissue = current.reissueRequest("D1", 2, "F1")
            if (mask and 15 == 15) {
                val items = if (DebugPreparationItem.OTHER in selected) expected else expected.take(4)
                assertEquals(items, publish?.preparationItems)
                assertEquals(items, reissue?.preparationItems)
            } else {
                assertNull(publish)
                assertNull(reissue)
            }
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
