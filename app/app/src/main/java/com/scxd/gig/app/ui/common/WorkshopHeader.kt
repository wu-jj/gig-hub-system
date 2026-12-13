package com.scxd.gig.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 各岗位页面共享本人组织和入口。角色按钮只进入当前身份页，切换账号仍须重新认证。 */
internal data class WorkshopHeader(
    val factoryName: String? = null,
    val workshopName: String? = null,
    val role: String = "",
    val name: String = "",
    val unread: Long = 0,
    val awaiting: Long = 0,
    val tasks: Long = 0,
    val isTab: Boolean = false,
    val openProfile: (() -> Unit)? = null,
    val openMessages: (() -> Unit)? = null,
    val openHome: (() -> Unit)? = null
)

internal val LocalWorkshopHeader = compositionLocalOf { WorkshopHeader() }
internal val WorkshopNavy = Color(0xFF153251)

/** 窄屏将组织、页面标题和身份分行。保留手动刷新、筛选和现场业务按钮。 */
@Composable
fun GigTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val header = LocalWorkshopHeader.current
    val organization = listOfNotNull(header.factoryName, header.workshopName).joinToString(" · ")
    val meta = subtitle ?: listOfNotNull(header.name.takeIf { it.isNotBlank() }, header.workshopName).joinToString(" · ")
    if (header.openProfile == null) {
        Surface(color = WorkshopNavy, contentColor = Color.White) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) HeaderButton("‹ 返回", onBack)
                Text(title, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
        return
    }
    Surface(color = WorkshopNavy, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onBack != null && !header.isTab) {
                    HeaderButton("‹ 返回", onBack)
                    Spacer(Modifier.weight(1f))
                } else {
                    Text(organization.ifBlank { "车间工单" }, Modifier.weight(1f), fontSize = 11.sp,
                        color = Color(0xFFCEE0F5), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (header.openMessages != null) {
                    Box {
                        HeaderButton("消息", header.openMessages)
                        if (header.unread > 0) {
                            Surface(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp),
                                color = Color(0xFFE85A30), shape = RoundedCornerShape(10.dp)) {
                                Text(header.unread.badge(), Modifier.padding(horizontal = 4.dp), color = Color.White,
                                    fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 16.sp)
                            }
                        }
                    }
                }
                HeaderButton(header.role.ifEmpty { "当前身份" }, header.openProfile, true)
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                // 深色标题栏中的文字按钮须保持高对比度，弹窗和正文继续使用页面主题。
                MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = Color.White)) {
                    if (onRefresh != null) {
                        IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新", modifier = Modifier.size(18.dp))
                        }
                    }
                    actions()
                }
            }
            if (meta.isNotBlank()) Text(meta, fontSize = 12.sp, lineHeight = 17.sp, color = Color(0xFFD6E4F5),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 顶部消息及身份按钮沿用原型的半透明描边。 */
@Composable
private fun HeaderButton(label: String, onClick: () -> Unit, identity: Boolean = false) {
    Surface(onClick = onClick, modifier = Modifier.heightIn(max = 36.dp), shape = RoundedCornerShape(if (identity) 20.dp else 9.dp),
        color = Color.White.copy(alpha = .12f), contentColor = Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = .32f))) {
        Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (identity) {
                Surface(color = Color.White.copy(alpha = .18f), shape = RoundedCornerShape(5.dp)) {
                    Text(if (label == "车间主任") "主" else label.take(1), Modifier.padding(horizontal = 5.dp),
                        color = Color.White, fontSize = 11.sp, lineHeight = 19.sp)
                }
            }
            Text(label, fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.Medium)
        }
    }
}

internal fun Long.badge() = if (this > 99) "99+" else toString()
