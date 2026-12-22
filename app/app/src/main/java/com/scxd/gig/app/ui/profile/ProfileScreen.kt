package com.scxd.gig.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.BuildConfig
import com.scxd.gig.app.core.constant.PermNames
import com.scxd.gig.app.ui.common.ConfirmDialog
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LabeledValue
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.LocalWorkshopHeader
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.Tone

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onBack: () -> Unit,
    onPendingPhotos: () -> Unit,
    onLoggedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { GigTopBar(title = "当前身份", onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val user = state.user
            LocalWorkshopHeader.current.openHome?.let { openHome ->
                TextButton(onClick = openHome) { Text("返回工作台") }
            }
            SectionCard(title = "账号") {
                LabeledValue("姓名", user?.displayName)
                LabeledValue("账号", user?.username)
                LabeledValue("工号", user?.employeeNo)
                LabeledValue("邮箱", user?.email)
                LabeledValue("工厂", LocalWorkshopHeader.current.factoryName)
                LabeledValue("车间", LocalWorkshopHeader.current.workshopName)
                LabeledValue("会话有效期", user?.sessionTimeoutSeconds?.let { "$it 秒" })
                Spacer(Modifier.height(6.dp))
                if (user == null || user.roles.isEmpty()) {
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

            SectionCard(
                title = "权限",
                trailing = {
                    TextButton(onClick = viewModel::togglePermissions) {
                        Text(if (state.showPermissions) "收起" else "展开")
                    }
                }
            ) {
                Text(
                    text = "共 ${user?.permissionCodes?.size ?: 0} 项。权限清单只在登录时下发，" +
                        "实际能否操作仍以服务端每次请求的判定为准。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.showPermissions && user != null) {
                    Spacer(Modifier.height(8.dp))
                    PermNames.names(user.permissionCodes).forEach { name ->
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }

            SectionCard(title = "本机照片") {
                Text(
                    text = "待同步 ${state.pendingPhotos} 张。照片按账号归属保存，退出或换号后不会替其他账号补传。",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onPendingPhotos) { Text("查看待同步照片") }
            }

            // 只有开发调试版可以切换服务，车间版不展示地址或修改提示。
            if (BuildConfig.DEBUG) {
                SectionCard(title = "服务地址") {
                    Text(
                        text = state.baseUrl,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "地址在登录页修改。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            NoticeBanner(
                text = "退出后本机会话立即失效；未上传的照片保留在本机，重新登录原账号后可继续补传。",
                tone = Tone.NEUTRAL
            )

            Button(
                onClick = { confirmLogout = true },
                enabled = !state.loggingOut,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.loggingOut) "正在退出…" else "退出登录")
            }
        }
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "退出登录",
            message = "退出后需要重新登录才能继续操作。本机未上传的照片会保留，不会丢失。",
            confirmText = "退出",
            danger = true,
            onConfirm = {
                confirmLogout = false
                viewModel.logout(onLoggedOut)
            },
            onDismiss = { confirmLogout = false }
        )
    }
}
