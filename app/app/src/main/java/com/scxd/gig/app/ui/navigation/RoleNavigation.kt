package com.scxd.gig.app.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.scxd.gig.app.data.repository.InboxSnapshot
import com.scxd.gig.app.ui.common.LocalWorkshopHeader
import com.scxd.gig.app.ui.common.WorkshopHeader
import com.scxd.gig.app.ui.common.WorkshopNavy
import com.scxd.gig.app.ui.common.badge
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.UserVo

/** 岗位底栏路由及其查询权限。 */
internal data class RoleTab(val route: String, val label: String, val permission: Long)

/** 多岗位账号仍可从首页进入其他已授权业务，底栏使用首个匹配岗位。 */
internal fun roleTabs(user: UserVo): List<RoleTab> {
    val tasks = when {
        user.hasDirectorWorkbench() -> return emptyList()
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
            RoleTab(Routes.statistics("REPAIR"), "统计", Perm.REPAIR_QUERY)
        )
        else -> return emptyList()
    }
    val leader = user.hasRole(Roles.PRODUCTION_MANAGER) || user.hasRole(Roles.FACTORY_DIRECTOR)
    val management = if (leader && user.canMonitor()) listOf(RoleTab(Routes.MONITOR, "管理", Perm.WORKFLOW_MONITOR)) else emptyList()
    return (tasks + management + RoleTab(Routes.MESSAGES, "消息", Perm.MESSAGE_QUERY)).filter { user.hasPermission(it.permission) }
}

/** 一线员工打开即到本人任务。管理与多岗位用户保留工作台，避免隐藏其他岗位入口。 */
internal fun UserVo.initialTaskRoute(): String? {
    if (roles.size != 1) return null
    return roleTabs(this).firstOrNull { it.route in setOf(
        Routes.DEBUG_INBOX, Routes.REPAIR_INBOX, Routes.INSPECTION_POOL, Routes.PURCHASE_APPROVALS
    ) }?.route
}

/** 主任的管理和个人待办由工单页菜单进入，不占用底栏。 */
internal fun directorTabs(user: UserVo): List<Pair<String, String>> = buildList {
    if (!user.hasDirectorWorkbench()) return@buildList
    add(Routes.HOME to "工单")
    add(Routes.DIRECTOR_TODOS to "待办")
    add(Routes.DIRECTOR_STATISTICS to "统计")
    if (user.hasPermission(Perm.MESSAGE_QUERY)) add(Routes.MESSAGES to "消息")
}

/** 只有当前身份底栏真正可达的路由才隐藏返回。兼岗时其他业务页仍应能返回入口页。 */
internal fun UserVo.isNavigationTab(route: String?): Boolean =
    if (hasDirectorWorkbench()) directorTabs(this).any { it.first == route }
    else roleTabs(this).any { it.route == route }

/** 顶栏消息从详情或统计页压栈进入，需保留返回原页的入口。 */
internal fun UserVo.isTopLevelTab(route: String?, previous: String?): Boolean =
    isNavigationTab(route) && (route != Routes.MESSAGES || previous == Routes.HOME)

/** 统计路由在导航栈中保存的是模板，按实参辨认当前岗位底栏。 */
internal fun navigationRoute(route: String?, type: String?): String? =
    if (route == Routes.STATISTICS_PATTERN && type != null) Routes.statistics(type) else route

/** 导航上下文只依赖本人登录响应。旧会话未返回名称时按组织编号显示。 */
internal fun workshopHeader(user: UserVo?, route: String?, inbox: InboxSnapshot, nav: NavHostController): WorkshopHeader {
    if (user == null || route in setOf(Routes.LOGIN, Routes.CAPTURE)) return WorkshopHeader()
    val tab = user.isTopLevelTab(route, nav.previousBackStackEntry?.destination?.route)
    return WorkshopHeader(
        factoryName = user.factoryName ?: user.factoryId?.let { "工厂 $it" },
        workshopName = user.workshopName ?: user.workshopId?.let { "车间 $it" },
        role = user.roles.firstOrNull().orEmpty(), name = user.displayLabel,
        unread = inbox.messages?.totalElements ?: 0L, awaiting = inbox.receiptCount ?: 0L,
        tasks = inbox.todos?.totalElements ?: 0L, isTab = tab,
        openProfile = { nav.navigate(Routes.PROFILE) { launchSingleTop = true } },
        openMessages = if (!user.hasPermission(Perm.MESSAGE_QUERY)) null else
            ({ if (route != Routes.MESSAGES) nav.navigate(Routes.MESSAGES) { launchSingleTop = true } }),
        openHome = { nav.popBackStack(Routes.HOME, false) }
    )
}

@Composable
internal fun RoleNavigation(user: UserVo?, selected: String, onNavigate: (String) -> Unit) {
    val tabs = user?.let(::roleTabs).orEmpty()
    if (tabs.isEmpty() || user == null) return
    if (selected != Routes.HOME && tabs.none { it.route == selected }) return
    val header = LocalWorkshopHeader.current
    val counters = rememberTabCounts(user, tabs, selected)
    WorkshopTabs(tabs.map {
        val count = when (it.route) {
            Routes.MESSAGES -> header.unread
            Routes.TODOS -> header.tasks
            else -> counters[it.route] ?: 0L
        }
        Triple(it.route, it.label, count)
    }, selected, onNavigate)
}

/** 工单与待办数取自车间工作台，消息数量取本人未读。 */
@Composable
internal fun WorkbenchBottomNavigation(
    user: UserVo,
    selected: String,
    onNavigate: (String) -> Unit,
    pendingTodos: Long = 0,
    activeOrders: Long = 0,
    unreadMessages: Long = 0
) {
    val tabs = directorTabs(user).map { (route, label) ->
        val count = when (route) {
            Routes.HOME -> activeOrders
            Routes.DIRECTOR_TODOS -> pendingTodos
            Routes.MESSAGES -> unreadMessages
            else -> 0L
        }
        Triple(route, label, count)
    }
    WorkshopTabs(tabs, selected, onNavigate)
}

/** 底栏使用原型中的短选中线和数量胶囊，保持系统手势区域可用。 */
@Composable
private fun WorkshopTabs(tabs: List<Triple<String, String, Long>>, selected: String, onNavigate: (String) -> Unit) {
    Surface {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth()) {
                tabs.forEach { (route, label, count) ->
                    val active = selected == route
                    val ink = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    Box(Modifier.weight(1f).heightIn(min = 56.dp).selectable(active, role = Role.Tab,
                        onClick = { if (!active) onNavigate(route) }), contentAlignment = Alignment.Center) {
                        if (active) Surface(Modifier.align(Alignment.TopCenter).width(26.dp).height(3.dp),
                            color = ink, shape = RoundedCornerShape(4.dp)) {}
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(label, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, color = ink)
                            if (count > 0) Surface(shape = RoundedCornerShape(10.dp),
                                color = if (active) WorkshopNavy else MaterialTheme.colorScheme.surfaceVariant) {
                                Text(count.badge(), Modifier.padding(horizontal = 5.dp),
                                    fontSize = 11.sp, lineHeight = 17.sp,
                                    color = if (active) androidx.compose.ui.graphics.Color.White else ink)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 维修主管与领导管理分开；岗位、车间范围查询和监控查询必须同时满足。 */
internal fun UserVo.canMonitor(): Boolean =
    hasPermission(Perm.WORKFLOW_SCHEDULE_QUERY) && hasPermission(Perm.WORKFLOW_MONITOR) &&
        (hasRole(Roles.WORKSHOP_DIRECTOR) || hasRole(Roles.PRODUCTION_MANAGER) ||
            hasRole(Roles.FACTORY_DIRECTOR) || hasRole(Roles.ADMIN))
