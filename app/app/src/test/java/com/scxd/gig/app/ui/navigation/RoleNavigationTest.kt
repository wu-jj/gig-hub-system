package com.scxd.gig.app.ui.navigation

import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.UserVo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleNavigationTest {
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
