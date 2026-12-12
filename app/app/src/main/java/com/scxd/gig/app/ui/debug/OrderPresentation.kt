package com.scxd.gig.app.ui.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.ui.common.LocalWorkshopHeader
import com.scxd.gig.app.ui.common.StatusChip
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.rememberAppContainer

/** 每个页面只读一次组织名称。非本车间单据不借用当前人的归属，无基础资料权限时仅显示原单编号。 */
internal data class OrderLocation(val factoryId: Long?, val workshopId: Long?, val factory: String?, val workshop: String?) {
    fun factoryLabel(id: Long?) = id?.let { factory?.takeIf { id == factoryId } ?: "#$id" } ?: "未绑定"
    fun workshopLabel(id: Long?) = id?.let { workshop?.takeIf { id == workshopId } ?: "#$id" } ?: "未绑定"
}

@Composable
internal fun rememberOrderLocation(): OrderLocation {
    val user = rememberAppContainer().sessionStore.user
    val header = LocalWorkshopHeader.current
    return OrderLocation(user?.factoryId, user?.workshopId, header.factoryName, header.workshopName)
}

/** 选择派发方式或优先级时，整行都可点，说明文字随选项展示。 */
@Composable
internal fun OrderOption(title: String, description: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (selected) colors.primaryContainer.copy(alpha = .42f) else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().selectable(
            selected = selected, enabled = enabled, role = Role.RadioButton,
            onClick = { if (!selected) onSelect() }
        )
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RadioButton(selected = selected, enabled = enabled, onClick = null)
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** 状态项较多时可横向滚动，选中态与查询条件一一对应。 */
@Composable
internal fun OrderFilters(
    options: List<Pair<String?, String>>, selected: String?, onSelect: (String?) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        items(options) { (key, label) ->
            val active = key == selected
            Surface(
                modifier = Modifier.padding(vertical = 6.dp)
                    .selectable(active, role = Role.Tab, onClick = { onSelect(key) }),
                shape = CircleShape,
                border = if (active) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface,
                contentColor = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Text(label, Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** 数量由各页面按接口的汇总口径传入，兼容单据、检验轮次和采购版本。 */
@Composable
internal fun OrderListHeading(title: String, count: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(count, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 列表以产品或机台为标题，卡尾动作默认进入原单，领取等写操作须由页面单独传入。 */
@Composable
internal fun OrderSummary(
    title: String, subtitle: String, status: String, tone: Tone,
    facts: List<Pair<String, String?>>, footer: String, hint: String, action: String,
    onOpen: () -> Unit, enabled: Boolean = true, openEnabled: Boolean = true,
    urgent: Boolean = false, onAction: () -> Unit = onOpen
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.outlineVariant), color = colors.surface
    ) {
        Column {
            Column(Modifier.fillMaxWidth().clickable(enabled = openEnabled, onClick = onOpen).padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OrderTitle(null, title, subtitle, status, tone)
                HorizontalDivider(color = colors.outlineVariant)
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    facts.forEachIndexed { index, (label, value) ->
                        if (index != 0) VerticalDivider(Modifier.padding(horizontal = 8.dp), color = colors.outlineVariant)
                        OrderFact(label, value, Modifier.weight(1f), compact = true)
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(footer, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    if (urgent) StatusChip("紧急", Tone.DANGER)
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().background(colors.surfaceVariant.copy(alpha = .38f))
                .padding(horizontal = 12.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onAction, enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) { Text(action) }
            }
        }
    }
}

/** 列表突出对象，进入详情后同时展现原单号。 */
@Composable
internal fun OrderTitle(no: String?, title: String, subtitle: String, status: String, tone: Tone) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            if (no != null) Text(no, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall)
            Text(title, fontWeight = FontWeight.Bold,
                style = if (no == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
            Text(subtitle, maxLines = if (no == null) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        StatusChip(status, tone)
    }
}

@Composable
private fun OrderFact(label: String, value: String?, modifier: Modifier, compact: Boolean = false) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value?.takeIf { it.isNotBlank() } ?: "—", style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold, maxLines = if (compact) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
    }
}

/** 票面短字段按两列排列，完整时间与故障说明允许换行。 */
@Composable
internal fun OrderFacts(vararg facts: Pair<String, String?>) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        facts.toList().chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (label, value) -> OrderFact(label, value, Modifier.weight(1f)) }
            }
        }
    }
}

/** 当前节点空心高亮；历史节点使用实心点。作废单不推测最后一个有效节点。 */
@Composable
internal fun OrderProgress(labels: List<String>, current: Int) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        labels.forEachIndexed { index, label ->
            val active = index == current
            val done = current > index || current == labels.lastIndex
            val color = if (done || active) colors.primary else colors.outlineVariant
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(18.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.fillMaxWidth()) {
                        val left = if (index == 0) colors.surface else color
                        val right = when {
                            index == labels.lastIndex -> colors.surface
                            done -> colors.primary
                            else -> colors.outlineVariant
                        }
                        Spacer(Modifier.weight(1f).height(2.dp).background(left))
                        Spacer(Modifier.weight(1f).height(2.dp).background(right))
                    }
                    Box(Modifier.size(11.dp).background(if (done) color else colors.surface, CircleShape)
                        .border(2.dp, color, CircleShape))
                }
                Text(label, style = MaterialTheme.typography.labelSmall,
                    color = if (active) colors.primary else colors.onSurfaceVariant,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
    HorizontalDivider()
    Spacer(Modifier.height(10.dp))
}
