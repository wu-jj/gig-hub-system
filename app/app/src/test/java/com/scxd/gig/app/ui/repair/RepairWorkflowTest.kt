package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.RepairAssignmentDto
import com.scxd.gig.app.data.model.RepairExceptionDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.data.model.RepairShiftDto
import com.scxd.gig.app.data.model.RepairWaitRecordDto
import com.scxd.gig.app.data.model.RepairWorkflowRequest
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.home.WorkbenchOrderType
import com.scxd.gig.app.ui.home.WorkbenchStatus
import com.scxd.gig.app.ui.navigation.Routes
import com.scxd.gig.app.ui.navigation.roleTabs
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** 维修流转的端侧契约。权限、计时和版本冲突的最终裁决由服务端测试覆盖。 */
class RepairWorkflowTest {
    private val worker = UserVo(userId = 5L, permissionCodes = listOf(Perm.REPAIR_ACCEPT, Perm.ATTACHMENT_UPLOAD))
    private val detail = RepairOrderDetailDto(
        order = RepairOrderDto(assigneeId = 5L, currentRoundNo = 2, status = "REPAIRING", businessVersion = 6)
    )

    @Test
    fun `本人接单与开工分开且回执不需要填写原因`() {
        val inbox = detail.copy(
            order = detail.order!!.copy(status = "WAIT_ACCEPT"),
            availableActions = listOf("DECLINE", "ACCEPT", "UNKNOWN")
        )
        val state = repairActions(inbox, worker)
        assertEquals(listOf(RepairAction.ACCEPT, RepairAction.DECLINE), state.actions)
        assertTrue(state.isDirect(RepairAction.DECLINE))
        assertFalse(state.arrivalPhoto)
        val accepted = inbox.copy(
            order = detail.order.copy(status = "ACCEPTED"),
            availableActions = listOf("START", "DECLINE", "HANDOVER")
        )
        assertTrue(repairActions(accepted, worker).actions.all { state.isDirect(it) })
        assertFalse(repairActions(accepted, worker).arrivalPhoto)
        assertEquals("已接单", Labels.repairStatus("ACCEPTED"))
    }

    @Test
    fun `改派后清除原员工办理动作且未授权操作不因旧权限而显示`() {
        val old = detail.copy(order = detail.order!!.copy(assigneeId = 7L, status = "WAIT_ACCEPT"))
        val actions = repairActions(old, worker)
        assertTrue(actions.actions.isEmpty())
        assertFalse(actions.arrivalPhoto)
        assertFalse(actions.completionPhoto)
        assertTrue(repairActions(detail.copy(availableActions = listOf("START")), null).actions.isEmpty())
    }

    @Test
    fun `只展示本人当前轮且仍有操作权限的原照`() {
        val original = AttachmentDto(roundNo = 2, stage = STAGE_ARRIVAL, uploaderId = 5L)
        val order = detail.copy(attachments = listOf(
            original, original.copy(roundNo = 1), original.copy(uploaderId = 6L), original.copy(stage = STAGE_SUPPLEMENT)
        ))
        assertEquals(listOf(original), repairActions(order, worker).originals)
        assertTrue(repairActions(order, worker.copy(userId = 6L)).originals.isEmpty())
        assertFalse(repairActions(order, worker).faultPhoto)
    }

    @Test
    fun `返工提交验收不能沿用上一轮凭证也不能跨过待料`() {
        val old = AttachmentDto(roundNo = 1, stage = STAGE_ARRIVAL)
        val completion = AttachmentDto(roundNo = 2, stage = STAGE_COMPLETION)
        val unfinished = detail.copy(availableActions = listOf("REQUEST_CONFIRM"), attachments = listOf(old, completion))
        assertTrue(repairActions(unfinished, worker).actions.isEmpty())
        val ready = unfinished.copy(attachments = unfinished.attachments + old.copy(roundNo = 2))
        assertEquals(listOf(RepairAction.REQUEST_CONFIRM), repairActions(ready, worker).actions)
        val waiting = ready.copy(waitRecords = listOf(RepairWaitRecordDto(open = true)))
        assertTrue(repairActions(waiting, worker).actions.isEmpty())
    }

    @Test
    fun `主任代记开工不能生成虚假的本人接收记录`() {
        val response = Json.decodeFromString<RepairOrderDetailDto>(
            """{"order":{"currentHandlerId":7},"currentHandlerName":"甲主任",
                "assignments":[{"id":1,"assignmentNo":3,"participantRole":"MAIN","employeeId":5,
                "status":"ACTIVE","receiptStatus":"PENDING","startedAt":"2026-12-12T08:00:00"}]}"""
        )
        assertEquals("本批次无本人回执", response.assignments.single().receiptLabel)
        assertEquals("甲主任", response.nameOf(7L))
        assertFalse(RepairActions().isDirect(RepairAction.PROXY_START))
        assertFalse(RepairActions().isDirect(RepairAction.RESUME))
    }

    @Test
    fun `协作本人结束无需选人领导代办必须选人`() {
        val helper = RepairAssignmentDto(
            id = 3, assignmentNo = 3, employeeId = 7, participantRole = "HELPER",
            receiptStatus = "ACCEPTED", status = "ACTIVE"
        )
        val joined = detail.copy(assignments = listOf(helper), availableActions = listOf("END_HELPER"))
        assertTrue(repairActions(joined, worker.copy(userId = 7)).isDirect(RepairAction.END_HELPER))
        assertFalse(repairActions(joined, worker.copy(userId = 9)).isDirect(RepairAction.END_HELPER))
        val ended = joined.copy(assignments = listOf(helper.copy(status = "ENDED")))
        assertTrue(repairActions(ended, worker).actions.isEmpty())
    }

    @Test
    fun `多车间协作只能审批本人获授权且未处理的申请`() {
        val item = RepairExceptionDto(
            exceptionNo = "EX1", exceptionType = "HELPER_APPROVAL", status = "OPEN", canApprove = true
        )
        val requests = detail.copy(
            availableActions = listOf("APPROVE_HELPER", "REJECT_HELPER"),
            exceptions = listOf(item, item.copy(exceptionNo = "EX2", canApprove = false),
                item.copy(exceptionNo = "EX3", status = "RESOLVED"))
        )
        assertEquals(listOf(item), requests.approvals)
        assertEquals(2, repairActions(requests, worker).actions.size)
        assertTrue(repairActions(requests.copy(exceptions = requests.exceptions.drop(1)), worker).actions.isEmpty())
    }

    @Test
    fun `协作人员拒接的核实权限不等于增援审批权`() {
        val issue = RepairExceptionDto("EX4", exceptionType = "DECLINE", status = "OPEN", canResolve = true)
        val response = detail.copy(
            availableActions = listOf("RESOLVE_HELPER", "APPROVE_HELPER"),
            exceptions = listOf(issue, issue.copy(exceptionNo = "EX5", status = "RESOLVED"))
        )
        assertEquals(listOf(issue), response.issuesFor(RepairAction.RESOLVE_HELPER))
        assertEquals(listOf(RepairAction.RESOLVE_HELPER), repairActions(response, worker).actions)
        assertTrue(RepairAction.CORRECT.requiresCandidate)
    }

    @Test
    fun `跨午夜班次排除已结束班次并识别替班人`() {
        val night = RepairShiftDto(
            id = 4, employeeId = 5, shiftType = "NIGHT", startAt = "2026-12-11T20:00:00",
            endAt = "2026-12-12T08:00:00", attendanceStatus = "NORMAL"
        )
        val now = LocalDateTime.parse("2026-12-12T07:50:00")
        assertTrue(night.isAssignable(5, now))
        assertFalse(night.isAssignable(5, now.plusMinutes(10)))
        val substituted = night.copy(attendanceStatus = "LEAVE", substituteId = 7L)
        assertFalse(substituted.isAssignable(5, now))
        assertTrue(substituted.isAssignable(7, now))
    }

    @Test
    fun `上级可从个人待办进入且无权限账号不展示业务入口`() {
        listOf(Roles.PRODUCTION_MANAGER, Roles.FACTORY_DIRECTOR).forEach {
            val leader = UserVo(roles = listOf(it), permissionCodes = listOf(Perm.TODO_QUERY, Perm.REPAIR_QUERY))
            assertEquals(listOf(Routes.TODOS, Routes.REPAIR_LIST), roleTabs(leader).map { tab -> tab.route })
            assertTrue(roleTabs(leader.copy(permissionCodes = emptyList())).isEmpty())
        }
        assertEquals("超时待介入", Labels.todoType("REPAIR_ESCALATE"))
        assertEquals("维修接单提醒", Labels.messageType("REPAIR_RECEIPT_REMINDER"))
    }

    @Test
    fun `维修工作台筛选不会把新的维修状态带到调试单`() {
        listOf(WorkbenchStatus.ACCEPTED, WorkbenchStatus.WAIT_COORDINATION, WorkbenchStatus.WAIT_HANDOVER).forEach {
            assertTrue(WorkbenchOrderType.REPAIR.supports(it))
            assertFalse(WorkbenchOrderType.DEBUG.supports(it))
            assertEquals(Labels.repairStatus(it.name), it.label)
        }
    }

    @Test
    fun `员工一键协助只提交工单请求标识业务版本和动作`() {
        val command = RepairWorkflowRequest("Q1", "R1", 3, "ASSIST")
        val json = Json.encodeToString(command)
        assertEquals("""{"requestId":"Q1","repairNo":"R1","businessVersion":3,"action":"ASSIST"}""", json)
        assertTrue(RepairActions().isDirect(RepairAction.ASSIST))
    }
}
