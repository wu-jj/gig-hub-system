package com.scxd.gig.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.scxd.gig.app.data.model.*
import com.scxd.gig.app.ui.common.LocalWorkshopHeader
import com.scxd.gig.app.ui.common.WorkerOrderListMode
import com.scxd.gig.app.ui.common.rememberAppContainer
import com.scxd.gig.app.ui.repair.repairQuery
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 只按已授权的岗位入口查询第一条及服务端总量。不能用已加载的卡片数代替总数。
 * 角标与本人列表采用相同的数据范围，任何一个采购状态取数失败时不显示不完整的合计。
 */
@Composable
internal fun rememberTabCounts(user: UserVo, tabs: List<RoleTab>, selected: String): Map<String, Long> {
    val app = rememberAppContainer()
    val header = LocalWorkshopHeader.current
    // 账号或岗位变化时清除上一身份的角标。同一身份轮询时保留当前值，避免数字闪烁。
    var counts by remember(user, tabs) { mutableStateOf(emptyMap<String, Long>()) }
    LaunchedEffect(user, tabs, selected, header.awaiting, header.tasks) {
        val id = user.userId ?: return@LaunchedEffect
        suspend fun purchases(status: String) = app.purchaseRepository
            .query(PurchaseQueryBody(status = status, latestOnly = true), 1, 1).getOrNull()?.totalElements
        suspend fun count(route: String): Long? = when (route) {
            Routes.DEBUG_INBOX, Routes.DEBUG_ASSIGNED -> app.debugRepository.query(
                DebugQueryBody(assigneeId = id, status = "WAIT_ACCEPT".takeIf { route == Routes.DEBUG_INBOX },
                    excludeWaitAccept = true.takeIf { route == Routes.DEBUG_ASSIGNED }), 1, 1
            ).getOrNull()?.totalElements
            Routes.REPAIR_INBOX, Routes.REPAIR_ASSIGNED -> {
                val mode = if (route == Routes.REPAIR_INBOX) WorkerOrderListMode.INBOX else WorkerOrderListMode.ASSIGNED
                app.repairRepository.query(repairQuery(mode, true, null, null), 1, 1).getOrNull()?.totalElements
            }
            Routes.INSPECTION_POOL -> app.debugRepository.inspectionPool(InspectionPoolBody(claimState = "ALL"),
                1, 1).getOrNull()?.totalElements
            Routes.INSPECTION_HISTORY -> app.debugRepository.inspectionHistory(null, 1, 1).getOrNull()?.totalElements
            Routes.PURCHASE_APPROVALS -> purchases("PENDING_APPROVAL")
            Routes.PURCHASE_FOLLOW -> coroutineScope {
                val amounts = listOf("APPROVED", "PROCURING", "ARRIVED").map { async { purchases(it) } }.awaitAll()
                if (amounts.any { it == null }) null else amounts.filterNotNull().sum()
            }
            else -> null
        }
        counts = coroutineScope {
            tabs.map { tab -> async { count(tab.route)?.let { tab.route to it } } }.awaitAll().filterNotNull().toMap()
        }
    }
    return counts
}
