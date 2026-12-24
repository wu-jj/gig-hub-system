package com.scxd.gig.app.ui.repair

import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.model.RepairAssignmentDto
import com.scxd.gig.app.data.model.RepairExceptionDto
import com.scxd.gig.app.data.model.RepairOrderDetailDto
import com.scxd.gig.app.data.model.RepairOrderDto
import com.scxd.gig.app.data.model.RepairShiftDto
import com.scxd.gig.app.data.model.RepairWaitRecordDto
import com.scxd.gig.app.data.model.RepairWorkflowRequest
import com.scxd.gig.app.data.model.UserAccountDto
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.common.retakeRequest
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
    @Test
    fun `报修默认指定维修员，仅主动选择随机派工后可不选人`() {
        val user = UserVo(factoryId = 1, workshopId = 8)
        val worker = UserAccountDto(id = 5, factoryId = 1, workshopId = 8, enabled = true, roles = listOf(Roles.REPAIRER))
        val candidates = listOf(worker, worker.copy(id = 6, enabled = false), worker.copy(id = 7, workshopId = 9),
            worker.copy(id = 8, factoryId = 2), worker.copy(id = 9, roles = listOf(Roles.DEBUGGER))).repairCandidates(user)
        assertEquals(listOf(worker), candidates)
        val form = RepairCreateViewModel.UiState(loading = false, machineId = 1L, faultDescription = "主轴异响",
            candidates = candidates, candidatesLoaded = true)
        assertEquals("DESIGNATED", form.assignType)
        assertFalse(form.canSubmit)
        assertTrue(form.copy(assigneeId = 5L).canSubmit)
        assertFalse(form.copy(assigneeId = 6L).canSubmit)
        assertFalse(form.copy(assigneeId = 5L, createdRepairNo = "R1").canSubmit)
        assertFalse(form.copy(assignType = "UNKNOWN").canSubmit)
        val random = form.copy(assignType = "RANDOM")
        assertTrue(random.canSubmit)
        assertFalse(random.copy(candidates = emptyList()).canSubmit)
        assertFalse(random.copy(faultDescription = "  ").canSubmit)
        assertFalse(random.copy(machineId = null).canSubmit)
    }

    private val worker = UserVo(userId = 5L, workshopId = 8L, roles = listOf(Roles.REPAIRER),
        permissionCodes = listOf(Perm.REPAIR_ACCEPT, Perm.ATTACHMENT_UPLOAD))
    private val main = RepairAssignmentDto(
        id = 9, assignmentNo = 3, roundNo = 2, employeeId = 5, participantRole = "MAIN",
        receiptStatus = "ACCEPTED", status = "ACTIVE"
    )
    private val detail = RepairOrderDetailDto(
        order = RepairOrderDto(workshopId = 8L, assigneeId = 5L, currentRoundNo = 2, currentAssignmentId = main.id,
            status = "REPAIRING", businessVersion = 6),
        assignments = listOf(main)
    )

    @Test
    fun `旧服务未返回派工序号时仍能打开详情并提示刷新而不拍无批次照片`() {
        val old = Json.decodeFromString<RepairOrderDetailDto>(
            """{"order":{"currentAssignmentId":9,"assigneeId":5,"currentRoundNo":2,"status":"ACCEPTED"},
                "assignments":[{"id":9,"participantRole":"MAIN","employeeId":5,
                "status":"ACTIVE","receiptStatus":"ACCEPTED"}],"availableActions":["START"]}"""
        )
        for (snapshot in listOf(old, old.copy(assignments = emptyList()))) {
            val actions = repairActions(snapshot, worker)
            assertTrue(actions.missingPhotoAssignment)
            assertFalse(actions.arrivalPhoto)
            assertFalse(actions.completionPhoto)
        }
    }

    @Test
    fun `同轮再次接手只允许补拍新批次原照，其他人和协作批次不影响单次主修旧照`() {
        val legacy = AttachmentDto(roundNo = 2, stage = STAGE_ARRIVAL, uploaderId = 5L)
        val current = legacy.copy(dispatchNo = 3)
        val first = detail.copy(
            attachments = listOf(legacy, legacy.copy(dispatchNo = 1), current),
            assignments = listOf(main, main.copy(id = 7, employeeId = 6, assignmentNo = 1, status = "ENDED"),
                main.copy(id = 8, participantRole = "HELPER", assignmentNo = 2, status = "ENDED"))
        )
        assertEquals(listOf(legacy, current), repairActions(first, worker).originals)
        val again = first.copy(assignments = first.assignments.map {
            if (it.assignmentNo == 1) it.copy(employeeId = 5) else it
        })
        assertEquals(listOf(current), repairActions(again, worker).originals)
    }

    @Test
    fun `到岗补拍重拍保留原照和英文原因，交接换轮或换人后不可替旧批次重拍`() {
        val photo = AttachmentDto(attachmentNo = "AT-000124", stage = STAGE_ARRIVAL, uploaderId = 5,
            roundNo = 2, dispatchNo = 3)
        val ticket = detail.copy(order = detail.order!!.copy(repairNo = "R1", machineCode = "M1"),
            attachments = listOf(photo))
        val actions = repairActions(ticket, worker)
        val failed = PendingPhotoEntity("P", "REPAIR", "R1", STAGE_SUPPLEMENT, 2, 3,
            machineCode = "M1", shotAt = "2026-12-24T21:10:41", filePath = "photo.jpg", ownerUserId = 5,
            relatedOriginalNo = "AT-000124", supplementReason = "abc",
            syncStatus = PendingPhotoEntity.STATUS_REJECTED, lastError = "文件超出服务端允许的大小")
        assertTrue(actions.canRetake(failed, ticket))
        val request = requireNotNull(failed.retakeRequest(5))
        assertEquals("AT-000124", request.relatedOriginalNo)
        assertEquals("abc", request.supplementReason)
        assertEquals(2, request.roundNo)
        assertEquals(3, request.dispatchNo)
        assertEquals("M1", request.uploadMachineCode)
        assertEquals(null, request.shotAt)
        assertEquals(null, failed.retakeRequest(6))
        assertEquals(null, failed.copy(lastError = "请求失败（502）").retakeRequest(5))
        assertFalse(actions.canRetake(failed.copy(dispatchNo = 1), ticket))
        assertFalse(actions.canRetake(failed.copy(roundNo = 1), ticket))
        assertFalse(actions.canRetake(failed.copy(relatedOriginalNo = "AT-000125"), ticket))
        assertFalse(repairActions(ticket, worker.copy(userId = 6L)).canRetake(failed, ticket))
    }

    @Test
    fun `确认接单前允许拒接，接单后只允许交接并等待到岗`() {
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
        val acceptedActions = repairActions(accepted, worker)
        assertEquals(listOf(RepairAction.HANDOVER), acceptedActions.actions)
        assertTrue(acceptedActions.showHandover("ACCEPTED"))
        assertFalse(acceptedActions.isDirect(RepairAction.HANDOVER))
        assertFalse(state.showHandover("WAIT_ACCEPT"))
        assertFalse(repairActions(accepted.copy(availableActions = listOf("DECLINE")), worker)
            .showHandover("ACCEPTED"))
        val invitation = main.copy(id = 10, participantRole = "HELPER", employeeId = 6,
            status = "PENDING", receiptStatus = "PENDING")
        val helper = detail.copy(assignments = listOf(main, invitation), availableActions = listOf("DECLINE"))
        assertTrue(RepairAction.DECLINE in repairActions(helper, worker.copy(userId = 6L)).actions)
        assertFalse(RepairAction.DECLINE in repairActions(helper, worker).actions)
        assertTrue(RepairAction.DECLINE in repairActions(inbox.copy(availableActions = listOf("DECLINE")), worker).actions)
        assertTrue(acceptedActions.arrivalPhoto)
        assertFalse(acceptedActions.completionPhoto)
        assertFalse(acceptedActions.applyPurchase)
        assertFalse(repairActions(accepted.copy(availableActions = emptyList()), worker).arrivalPhoto)
        assertFalse(repairActions(accepted, worker.copy(permissionCodes = emptyList())).arrivalPhoto)
        assertFalse(repairActions(accepted, worker.copy(userId = 6L)).arrivalPhoto)
        assertFalse(repairActions(accepted, worker.copy(workshopId = 9L)).arrivalPhoto)
        assertFalse(repairActions(accepted, worker.copy(roles = emptyList())).arrivalPhoto)
        assertEquals("已接单", Labels.repairStatus("ACCEPTED"))
    }

    @Test
    fun `返工与同轮改派直接拍到岗照，代记后无照片仍不能完工`() {
        val oldArrival = AttachmentDto(roundNo = 2, stage = STAGE_ARRIVAL, uploaderId = 6L)
        val changed = detail.copy(attachments = listOf(oldArrival), availableActions = listOf("START"))
        for (status in listOf("REWORKING", "ACCEPTED")) {
            val actions = repairActions(changed.copy(order = detail.order!!.copy(status = status)), worker)
            assertTrue(actions.arrivalPhoto)
            assertFalse(actions.completionPhoto)
        }
        val proxy = repairActions(detail, worker)
        assertTrue(proxy.arrivalPhoto)
        assertFalse(proxy.completionPhoto)
        val arrived = repairActions(changed, worker)
        assertFalse(arrived.arrivalPhoto)
        assertTrue(arrived.completionPhoto)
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
        val photos = ready.attachments.map { it.copy(uploaderId = 5L, dispatchNo = 3) }
        val completed = repairActions(ready.copy(attachments = photos), worker)
        assertFalse(completed.arrivalPhoto)
        assertFalse(completed.completionPhoto)
        assertEquals(photos.filter { it.roundNo == 2 }, completed.originals)
        assertEquals(RepairAction.REQUEST_CONFIRM, completed.primary)
        val handedOver = ready.copy(order = detail.order!!.copy(status = "ACCEPTED"))
        assertTrue(repairActions(handedOver, worker).actions.isEmpty())
        val waiting = ready.copy(waitRecords = listOf(RepairWaitRecordDto(open = true)))
        assertTrue(repairActions(waiting, worker).actions.isEmpty())
    }

    @Test
    fun `仅授权待确认轮次可验收且现场确认照选填`() {
        val pending = detail.copy(order = detail.order!!.copy(status = "WAIT_CONFIRM"),
            availableActions = listOf("CONFIRM"))
        val manager = UserVo(userId = 7L, permissionCodes = emptyList())
        val actions = repairActions(pending, manager)
        assertEquals(RepairAction.CONFIRM, actions.primary)
        assertFalse(actions.confirmPhoto)
        val director = manager.copy(roles = listOf(Roles.WORKSHOP_DIRECTOR), workshopId = 8L,
            permissionCodes = listOf(Perm.ATTACHMENT_UPLOAD))
        assertTrue(repairActions(pending, director).confirmPhoto)
        val escalated = repairActions(pending, director.copy(workshopId = 9L))
        assertEquals(RepairAction.CONFIRM, escalated.primary)
        assertFalse(escalated.confirmPhoto)
        assertFalse(repairActions(pending, director.copy(roles = listOf(Roles.ADMIN))).confirmPhoto)
        assertTrue(repairActions(pending.copy(availableActions = emptyList()), manager).actions.isEmpty())
        assertTrue(repairActions(pending.copy(order = detail.order), manager).actions.isEmpty())
        assertTrue(repairActions(pending.copy(order = pending.order!!.copy(currentRoundNo = null)), manager).actions.isEmpty())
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
