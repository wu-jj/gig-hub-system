package com.scxd.gig.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.navigation.Routes

private data class HomeEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String,
    val permission: Long,
    /** 额外要求的角色。接口权限与角色不是一一对应时用它收紧入口。 */
    val role: String? = null
)

private val ALL_ENTRIES = listOf(
    HomeEntry("调试单", "派单、接单、反馈与送检", Icons.Default.Build, Routes.DEBUG_LIST, Perm.DEBUG_QUERY),
    HomeEntry("新建调试单", "保存待准备", Icons.Default.AddCircleOutline, Routes.DEBUG_CREATE, Perm.DEBUG_CREATE),
    // 待检池的服务层只放行检验员，主任虽有 100114 权限但调用会被拒，所以入口按角色收紧。
    HomeEntry("待检池", "领取与判定", Icons.Default.FactCheck, Routes.INSPECTION_POOL, Perm.DEBUG_INSPECTION_POOL, Roles.INSPECTOR),
    HomeEntry("维修单", "接单、完工与确认", Icons.Default.Handyman, Routes.REPAIR_LIST, Perm.REPAIR_QUERY),
    HomeEntry("新建报修", "报修派工", Icons.Default.AddCircleOutline, Routes.REPAIR_CREATE, Perm.REPAIR_CREATE),
    HomeEntry("采购", "申请、审批与到货", Icons.Default.ShoppingCart, Routes.PURCHASE_LIST, Perm.PURCHASE_QUERY),
    HomeEntry("站内消息", "派单与结果通知", Icons.Default.Notifications, Routes.MESSAGES, Perm.MESSAGE_QUERY),
    HomeEntry("我的待办", "按单据归集的任务", Icons.Default.Checklist, Routes.TODOS, Perm.TODO_QUERY)
)

private fun visibleEntries(user: UserVo?): List<HomeEntry> {
    if (user == null) return emptyList()
    return ALL_ENTRIES.filter { entry ->
        user.hasPermission(entry.permission) && (entry.role == null || user.hasRole(entry.role))
    }
}

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigate: (String) -> Unit,
    onProfile: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val entries = remember(state.user) { visibleEntries(state.user) }

    Scaffold(
        topBar = {
            GigTopBar(
                title = "工作台",
                onRefresh = viewModel::refresh,
                actions = {
                    IconButton(onClick = onProfile) {
                        Icon(Icons.Default.AccountCircle, contentDescription = "当前身份")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IdentityCard(state.user)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    label = "未读消息",
                    value = state.unreadMessages.toString(),
                    tone = if (state.unreadMessages > 0) Tone.WARNING else Tone.NEUTRAL,
                    onClick = { onNavigate(Routes.MESSAGES) },
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "待办",
                    value = state.pendingTodos.toString(),
                    tone = if (state.pendingTodos > 0) Tone.INFO else Tone.NEUTRAL,
                    onClick = { onNavigate(Routes.TODOS) },
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "待同步照片",
                    value = state.pendingPhotos.toString(),
                    tone = if (state.pendingPhotos > 0) Tone.DANGER else Tone.NEUTRAL,
                    onClick = { onNavigate(Routes.PENDING_PHOTOS) },
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.error != null) {
                NoticeBanner(text = state.error!!, tone = Tone.WARNING)
            }

            if (entries.isEmpty()) {
                EmptyBlock("当前账号没有可用的业务入口")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    entries.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { entry ->
                                EntryTile(
                                    entry = entry,
                                    onClick = { onNavigate(entry.route) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (row.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IdentityCard(user: UserVo?) {
    SectionCard {
        if (user == null) {
            Text("未登录", style = MaterialTheme.typography.bodyMedium)
            return@SectionCard
        }
        Text(
            text = user.displayLabel,
            style = MaterialTheme.typography.titleMedium
        )
        val account = listOfNotNull(
            user.employeeNo?.takeIf { it.isNotBlank() },
            user.username?.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        if (account.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = account,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        if (user.roles.isEmpty()) {
            Text(
                text = "未分配业务角色",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                user.roles.forEach { role -> StatusChip(text = role, tone = Tone.INFO) }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    tone: Tone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = when (tone) {
                    Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.primary
                }
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EntryTile(
    entry: HomeEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Text(text = entry.title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(
                text = entry.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
