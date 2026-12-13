package com.scxd.gig.app.ui.monitor

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.data.model.*
import com.scxd.gig.app.ui.navigation.Routes
import com.scxd.gig.app.ui.navigation.canMonitor
import com.scxd.gig.app.ui.navigation.roleTabs
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

/** 覆盖真实岗位入口、车间切换、授权撤回、筛选口径与只读规则展示。 */
class MonitorTest {
    private val permissions = listOf(Perm.WORKFLOW_MONITOR, Perm.WORKFLOW_SCHEDULE_QUERY)
    private val workshop = WorkflowWorkshop(8, "装配", 1)
    private val snapshot = WorkflowMonitor(8, "装配", "2026-12-11T09:30:00", emptyList(), emptyList())
    private val rules = WorkflowRules(8, 10, 15, 30, 30, 30, 15, 0, editable = false)
    private val issue = MonitorIssue("1", "WX01", "机台", "WAIT_CONFIRM", "WAIT_CONFIRM", level = 0, overdue = false)

    @Test
    fun `领导同时满足岗位和两个查询权限才能进入且主管无管理入口`() {
        for (role in listOf(Roles.WORKSHOP_DIRECTOR, Roles.PRODUCTION_MANAGER, Roles.FACTORY_DIRECTOR, Roles.ADMIN)) {
            val leader = UserVo(roles = listOf(role), permissionCodes = permissions)
            assertTrue(leader.canMonitor())
            permissions.forEach { assertFalse(leader.copy(permissionCodes = listOf(it)).canMonitor()) }
            if (role == Roles.PRODUCTION_MANAGER || role == Roles.FACTORY_DIRECTOR) {
                assertEquals(Routes.MONITOR, roleTabs(leader).single().route)
            }
        }
        for (role in listOf(Roles.REPAIR_SUPERVISOR, Roles.REPAIRER, Roles.INSPECTOR, Roles.DEBUGGER)) {
            val user = UserVo(roles = listOf(role), permissionCodes = permissions)
            assertFalse(user.canMonitor())
            assertTrue(roleTabs(user).none { it.route == Routes.MONITOR })
        }
    }

    @Test
    fun `待验收和待回应不能按上报或类型推算逾期且空用户不匹配待办`() {
        assertFalse(issue.matches("", "", Attention.OVERDUE, null))
        assertFalse(issue.matches("", "", Attention.MINE, null))
        assertTrue(issue.matches("", "", Attention.UNASSIGNED, 5))
        val reported = issue.copy(type = "UNANSWERED", level = 1, handlerId = 5)
        assertTrue(reported.matches("wx", "UNANSWERED", Attention.MINE, 5))
        assertFalse(reported.matches("", "", Attention.OVERDUE, 5))
        assertTrue(reported.matches("机台", "", Attention.REPORTED, 5))
        assertFalse(reported.matches("", "WAIT_CONFIRM", Attention.ALL, 5))
        assertTrue(issue.copy(overdue = true).matches("", "", Attention.OVERDUE, 5))
    }

    @Test
    fun `多人多单保留脱敏任务且详情须双重授权`() {
        val person = Json.decodeFromString<MonitorPerson>("""{
            "userId":4,"name":"张工","roles":["维修员"],"shiftLabel":"白班","onShift":true,"state":"WORKING",
            "tasks":[{"bizType":"REPAIR","role":"协作","status":"维修中"},
                     {"bizType":"DEBUG","bizNo":"TS-3","role":"调试","status":"调试中","canOpen":true}]
        }""")
        assertTrue(person.matches("ts-3", "WORKING"))
        assertFalse(person.matches("维修", "BLOCKED"))
        val user = UserVo(permissionCodes = listOf(Perm.DEBUG_DETAIL, Perm.REPAIR_DETAIL))
        assertFalse(user.canOpenOrder("REPAIR", null, true))
        assertFalse(user.canOpenOrder("REPAIR", "WX01", false))
        assertTrue(user.canOpenOrder("DEBUG", "TS-3", true))
        assertFalse(user.canOpenOrder("PURCHASE", "CG01", true))
        assertFalse(user.canOpenOrder("UNKNOWN", "X", true))
    }

    @Test
    fun `按服务端快照计算跨日等待且不显示负时长`() {
        assertEquals("1 小时 10 分钟", elapsed("2026-12-10T23:55:00", "2026-12-11 01:05:00"))
        assertNull(elapsed(null, snapshot.asOf))
        assertNull(elapsed("2026-12-11T09:31:00", snapshot.asOf))
    }

    @Test
    fun `任一接口拒绝访问均清空车间和快照`() = runBlocking {
        for (code in listOf(401, 403)) {
            val error = ApiException(code, "拒绝访问")
            val options = listOf(workshop)
            val cleared = MonitorState(loading = false, error = "拒绝访问", accessDenied = true)
            withTimeout(2_000) {
                assertEquals(cleared, loadMonitor(options, workshop, { awaitCancellation() }, { Result.failure(error) }))
                assertEquals(cleared, loadMonitor(options, workshop, { Result.failure(error) }, { awaitCancellation() }))
            }
        }
    }

    @Test
    fun `车间不符拒绝混用且规则异常不影响同车间监控`() = runBlocking {
        val wrong = loadMonitor(listOf(workshop), workshop, { Result.success(snapshot.copy(workshopId = 9)) },
            { Result.success(rules.copy(workshopId = 9)) })
        assertNull(wrong.snapshot)
        assertNull(wrong.rules)
        val partial = loadMonitor(listOf(workshop), workshop, { Result.success(snapshot) },
            { Result.failure(ApiException(500, "加载失败")) })
        assertEquals(snapshot, partial.snapshot)
        assertEquals("加载失败", partial.rulesError)
        assertFalse(partial.accessDenied)
    }

    @Test
    fun `同厂经理和厂长可从业务底栏进入管理且兼任主任只使用主任底栏`() {
        val permitted = permissions + listOf(Perm.REPAIR_QUERY, Perm.TODO_QUERY, Perm.MESSAGE_QUERY)
        for (role in listOf(Roles.PRODUCTION_MANAGER, Roles.FACTORY_DIRECTOR)) {
            val leader = UserVo(factoryId = 1L, roles = listOf(role), permissionCodes = permitted)
            assertEquals(listOf(Routes.TODOS, Routes.REPAIR_LIST, Routes.MONITOR, Routes.MESSAGES),
                roleTabs(leader).map { it.route })
            val mixed = leader.copy(roles = listOf(role, Roles.WORKSHOP_DIRECTOR),
                permissionCodes = permitted + Perm.DEBUG_QUERY)
            assertTrue(mixed.canMonitor())
            assertTrue(roleTabs(mixed).isEmpty())
            val writeOnly = leader.copy(permissionCodes = listOf(100220L))
            assertFalse(writeOnly.canMonitor())
        }
    }

    @Test
    fun `手动切换和原车间授权失效均清空旧快照与规则，范围为空时清空选择`() {
        val other = workshop.copy(id = 9L, factoryId = 2L)
        val initial = MonitorState(listOf(workshop, other), workshop, snapshot, rules, loading = false)
        assertEquals(MonitorState(initial.workshops, other), initial.withWorkshops(initial.workshops, other.id))
        assertEquals(MonitorState(listOf(other), other), initial.withWorkshops(listOf(other), workshop.id))
        assertEquals(MonitorState(loading = false), initial.withWorkshops(emptyList(), workshop.id))
        val retained = initial.withWorkshops(listOf(workshop), workshop.id)
        assertEquals(listOf(workshop), retained.workshops)
        assertEquals(snapshot, retained.snapshot)
        assertEquals(rules, retained.rules)
    }

    @Test
    fun `业务查询失败保留只读规则，网络错误允许下次自动重试`() = runBlocking {
        val partial = loadMonitor(listOf(workshop), workshop, { Result.failure(ApiException(0, "错误详情")) },
            { Result.success(rules) })
        assertNull(partial.snapshot)
        assertEquals("加载失败，请检查网络或稍后再试", partial.error)
        assertEquals(rules, partial.rules)
        assertFalse(partial.accessDenied)
        assertFalse(partial.loading)
    }

    @Test
    fun `班外仍在协作可按任务岗位和状态查找，脱敏单号不留多余分隔符`() {
        val task = MonitorTask("REPAIR", "", "跨车间协作", "协作", "维修中")
        val person = MonitorPerson(5L, "李工", listOf("维修员"), "夜班", onShift = false,
            state = "WORKING", tasks = listOf(task))
        assertEquals("维修员 · 夜班 · 非当班", person.shiftDescription())
        assertEquals("维修员 · 未排班", person.copy(shiftLabel = "未排班").shiftDescription())
        assertEquals("维修员 · 夜班 · 当班", person.copy(onShift = true).shiftDescription())
        assertEquals("维修", task.description())
        assertTrue(person.matches("维修中", "WORKING"))
        assertTrue(person.matches("夜班", "WORKING"))
        assertTrue(issue.matches("待验收", "", Attention.ALL, 5L))
    }

    @Test
    fun `维护人缺少名称时展示账号，只有无维护记录才显示系统默认`() {
        assertEquals("版本 0 · 系统默认规则", rules.revision())
        val updated = rules.copy(version = 1, updatedBy = 9L, updatedByName = "", updatedAt = snapshot.asOf)
        assertEquals("版本 1 · 账号 #9 · 2026-12-11 09:30:00", updated.revision())
    }
}
