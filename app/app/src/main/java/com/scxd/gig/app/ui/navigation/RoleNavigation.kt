package com.scxd.gig.app.ui.navigation

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.UserVo

internal data class RoleTab(val route: String, val label: String, val permission: Long)

/** 多岗位账号仍可从首页进入其他已授权业务，底栏使用首个匹配岗位。 */
internal fun roleTabs(user: UserVo): List<RoleTab> {
    val tasks = when {
        user.hasRole(Roles.WORKSHOP_DIRECTOR) -> return emptyList()
        user.hasRole(Roles.PRODUCTION_MANAGER) || user.hasRole(Roles.FACTORY_DIRECTOR) -> listOf(
            RoleTab(Routes.TODOS, "待办介入", Perm.TODO_QUERY),
            RoleTab(Routes.REPAIR_LIST, "维修单", Perm.REPAIR_QUERY)
        )
        user.hasRole(Roles.REPAIR_SUPERVISOR) -> listOf(
            RoleTab(Routes.PURCHASE_APPROVALS, "待审批", Perm.PURCHASE_QUERY),
            RoleTab(Routes.PURCHASE_FOLLOW, "采购跟进", Perm.PURCHASE_QUERY),
            RoleTab(Routes.statistics("REPAIR"), "统计", Perm.REPAIR_QUERY)
        )
        user.hasRole(Roles.INSPECTOR) -> listOf(
            RoleTab(Routes.INSPECTION_POOL, "待检验", Perm.DEBUG_INSPECTION_POOL),
            RoleTab(Routes.INSPECTION_HISTORY, "检验记录", Perm.DEBUG_QUERY)
        )
        user.hasRole(Roles.DEBUGGER) -> listOf(
            RoleTab(Routes.DEBUG_INBOX, "待接单", Perm.DEBUG_QUERY),
            RoleTab(Routes.DEBUG_ASSIGNED, "我的调试", Perm.DEBUG_QUERY),
            RoleTab(Routes.statistics("DEBUG"), "统计", Perm.DEBUG_QUERY)
        )
        user.hasRole(Roles.REPAIRER) -> listOf(
            RoleTab(Routes.REPAIR_INBOX, "待接单", Perm.REPAIR_QUERY),
            RoleTab(Routes.REPAIR_ASSIGNED, "我的维修", Perm.REPAIR_QUERY),
            RoleTab(Routes.TODOS, "待办", Perm.TODO_QUERY),
            RoleTab(Routes.statistics("REPAIR"), "统计", Perm.REPAIR_QUERY)
        )
        else -> return emptyList()
    }
    return (tasks + RoleTab(Routes.MESSAGES, "消息", Perm.MESSAGE_QUERY)).filter { user.hasPermission(it.permission) }
}

@Composable
internal fun RoleNavigation(user: UserVo?, selected: String, onNavigate: (String) -> Unit) {
    val tabs = user?.let(::roleTabs).orEmpty()
    if (tabs.isEmpty()) return

    HorizontalDivider()
    NavigationBar {
        tabs.forEach { tab ->
            NavigationBarItem(
                selected = selected == tab.route,
                onClick = { if (selected != tab.route) onNavigate(tab.route) },
                icon = { Text(tab.label) }
            )
        }
    }
}
