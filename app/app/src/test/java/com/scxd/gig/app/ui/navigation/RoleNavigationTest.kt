package com.scxd.gig.app.ui.navigation

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.home.workbenchMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 核验单岗位首屏、兼岗入口、菜单权限和跨页返回。 */
class RoleNavigationTest {
    private val permissions = listOf(
        Perm.DEBUG_QUERY, Perm.REPAIR_QUERY, Perm.MESSAGE_QUERY, Perm.TODO_QUERY, Perm.PURCHASE_QUERY,
        Perm.DEBUG_INSPECTION_POOL, Perm.WORKFLOW_SCHEDULE_QUERY, Perm.WORKFLOW_MONITOR
    )

    @Test
    fun `主任底栏仅有工单待办统计消息且管理从授权菜单返回`() {
        val director = UserVo(roles = listOf(Roles.WORKSHOP_DIRECTOR), permissionCodes = permissions)
        assertEquals(listOf(Routes.HOME to "工单", Routes.DIRECTOR_TODOS to "待办",
            Routes.DIRECTOR_STATISTICS to "统计", Routes.MESSAGES to "消息"), directorTabs(director))
        assertTrue(roleTabs(director).isEmpty())
        assertNull(director.initialTaskRoute())
        val menu = workbenchMenu(director)
        assertEquals("领导管理", menu.single { it.route == Routes.MONITOR }.label)
        assertTrue(menu.any { it.route == Routes.TODOS })
        assertFalse(director.isNavigationTab(Routes.MONITOR))
        assertFalse(director.isNavigationTab(Routes.TODOS))
        assertTrue(director.isNavigationTab(Routes.DIRECTOR_TODOS))
        for (missing in listOf(Perm.WORKFLOW_MONITOR, Perm.WORKFLOW_SCHEDULE_QUERY)) {
            val restricted = director.copy(permissionCodes = permissions - missing)
            assertFalse(workbenchMenu(restricted).any { it.route == Routes.MONITOR })
        }
        val noMessages = director.copy(permissionCodes = permissions - Perm.MESSAGE_QUERY)
        assertFalse(noMessages.isNavigationTab(Routes.MESSAGES))
        assertEquals(3, directorTabs(noMessages).size)
    }

    @Test
    fun `维修员直达待接单且个人待办与采购从工作台进入后显示返回`() {
        val repairer = UserVo(roles = listOf(Roles.REPAIRER), permissionCodes = permissions)
        assertEquals(Routes.REPAIR_INBOX, repairer.initialTaskRoute())
        assertEquals(listOf(Routes.REPAIR_INBOX, Routes.REPAIR_ASSIGNED, Routes.statistics("REPAIR"), Routes.MESSAGES),
            roleTabs(repairer).map { it.route })
        assertEquals(listOf("待接单", "我的维修", "统计", "消息"), roleTabs(repairer).map { it.label })
        assertFalse(repairer.isNavigationTab(Routes.TODOS))
        assertFalse(repairer.isNavigationTab(Routes.PURCHASE_LIST))
        assertNull(repairer.copy(permissionCodes = permissions - Perm.REPAIR_QUERY).initialTaskRoute())
        assertTrue(workbenchMenu(repairer).isEmpty())
    }

    @Test
    fun `经理厂长保留管理标签兼任主任时管理移至工单页菜单`() {
        for (role in listOf(Roles.PRODUCTION_MANAGER, Roles.FACTORY_DIRECTOR)) {
            val leader = UserVo(roles = listOf(role), permissionCodes = permissions)
            assertTrue(leader.isNavigationTab(Routes.MONITOR))
            assertTrue(leader.isNavigationTab(Routes.TODOS))
            assertNull(leader.initialTaskRoute())
            val mixed = leader.copy(roles = listOf(role, Roles.WORKSHOP_DIRECTOR))
            assertTrue(roleTabs(mixed).isEmpty())
            assertEquals(4, directorTabs(mixed).size)
            assertFalse(mixed.isNavigationTab(Routes.MONITOR))
            assertTrue(workbenchMenu(mixed).any { it.route == Routes.MONITOR })
            // 缺少主任工作台所需的调试查询权限时，仍应能走独立的经理或厂长入口。
            val partial = mixed.copy(permissionCodes = permissions - Perm.DEBUG_QUERY)
            assertTrue(directorTabs(partial).isEmpty())
            assertTrue(partial.isNavigationTab(Routes.MONITOR))
        }
    }

    @Test
    fun `统计恢复按实际业务线识别底栏且顶栏消息可回退到统计或详情`() {
        val mixed = UserVo(roles = listOf(Roles.DEBUGGER, Roles.REPAIRER), permissionCodes = permissions)
        assertNull(mixed.initialTaskRoute())
        val debug = navigationRoute(Routes.STATISTICS_PATTERN, "DEBUG")
        val repair = navigationRoute(Routes.STATISTICS_PATTERN, "REPAIR")
        assertEquals(Routes.statistics("DEBUG"), debug)
        assertEquals(Routes.statistics("REPAIR"), repair)
        assertTrue(mixed.isNavigationTab(debug))
        assertTrue(mixed.canViewStatistics("REPAIR"))
        assertFalse(mixed.isNavigationTab(repair))
        assertFalse(mixed.isNavigationTab(navigationRoute(Routes.STATISTICS_PATTERN, null)))
        assertTrue(mixed.isTopLevelTab(Routes.MESSAGES, Routes.HOME))
        assertFalse(mixed.isTopLevelTab(Routes.MESSAGES, Routes.REPAIR_DETAIL))
        assertFalse(mixed.isTopLevelTab(Routes.MESSAGES, Routes.STATISTICS_PATTERN))
        assertEquals(Routes.MESSAGES, navigationRoute(Routes.MESSAGES, null))
    }

    @Test
    fun `单岗位按授权直达任务而兼岗不跳过工作台`() {
        val expected = mapOf(Roles.INSPECTOR to Routes.INSPECTION_POOL,
            Roles.REPAIR_SUPERVISOR to Routes.PURCHASE_APPROVALS, Roles.DEBUGGER to Routes.DEBUG_INBOX)
        for ((role, route) in expected) {
            val user = UserVo(roles = listOf(role), permissionCodes = permissions)
            assertEquals(route, user.initialTaskRoute())
            assertNull(user.copy(roles = listOf(role, Roles.REPAIRER)).initialTaskRoute())
        }
    }
    @Test
    fun `检验员只有已授权的待检与历史入口且不能打开统计`() {
        val inspector = UserVo(roles = listOf(Roles.INSPECTOR),
            permissionCodes = listOf(Perm.DEBUG_INSPECTION_POOL, Perm.DEBUG_QUERY))
        assertEquals(listOf(Routes.INSPECTION_POOL, Routes.INSPECTION_HISTORY), roleTabs(inspector).map { it.route })
        assertFalse(inspector.canViewStatistics("DEBUG"))
    }

    @Test
    fun `主管看到采购审批跟进和维修统计且无调试统计`() {
        val supervisor = UserVo(roles = listOf(Roles.REPAIR_SUPERVISOR),
            permissionCodes = listOf(Perm.PURCHASE_QUERY, Perm.REPAIR_QUERY, Perm.DEBUG_QUERY))
        assertEquals(listOf(Routes.PURCHASE_APPROVALS, Routes.PURCHASE_FOLLOW, Routes.statistics("REPAIR")),
            roleTabs(supervisor).map { it.route })
        assertTrue(supervisor.canViewStatistics("REPAIR"))
        assertFalse(supervisor.canViewStatistics("DEBUG"))
    }
}
