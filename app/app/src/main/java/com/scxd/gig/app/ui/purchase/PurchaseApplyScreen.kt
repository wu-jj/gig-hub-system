package com.scxd.gig.app.ui.purchase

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.ui.common.ActionBar
import com.scxd.gig.app.ui.common.FormTextField
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.SectionDivider
import com.scxd.gig.app.ui.common.Tone

/**
 * 采购申请与驳回后重提。
 *
 * 物品行按申请顺序提交，行序即服务端 seq；每行必须完整，缺项时提交按钮不可用。
 */
@Composable
fun PurchaseApplyScreen(
    viewModel: PurchaseApplyViewModel,
    repairNo: String,
    roundNo: Int,
    onBack: () -> Unit,
    onCreated: (String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            GigTopBar(
                title = if (viewModel.isResubmit) "重新提交采购申请" else "采购申请",
                onBack = onBack
            )
        },
        bottomBar = {
            ActionBar {
                val created = state.createdPurchaseNo
                if (created != null) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.weight(1f)
                    ) { Text("返回维修单") }
                    Button(
                        onClick = { onCreated(created) },
                        modifier = Modifier.weight(1f)
                    ) { Text("查看采购单") }
                } else {
                    Button(
                        onClick = viewModel::submit,
                        enabled = state.canSubmit,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (state.submitting) "提交中…" else "提交采购申请") }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.message != null) {
                NoticeBanner(text = state.message!!, tone = state.messageTone)
            }

            // 重提明细尚未加载或已失效时，不开放空白编辑器。
            if (state.items.isEmpty()) return@Column

            NoticeBanner(
                text = if (viewModel.isResubmit) {
                    "重提会沿用原采购组并递增版本，旧版本的明细与驳回原因保持不变。"
                } else {
                    "提交后维修单进入采购中并开始待料；领用或说明原因恢复后才结束待料。"
                },
                tone = Tone.INFO
            )

            SectionCard(title = "关联单据") {
                Text(
                    text = "关联工单 $repairNo · 第 $roundNo 轮 · 可添加多条物品",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            SectionCard(
                title = "物品明细（${state.items.size} 项）",
                trailing = {
                    TextButton(onClick = viewModel::addItem) { Text("＋ 添加物品") }
                }
            ) {
                state.items.forEachIndexed { index, item ->
                    if (index > 0) SectionDivider()
                    ItemEditor(
                        index = index,
                        item = item,
                        canRemove = state.items.size > 1,
                        onChange = { transform -> viewModel.onItemChange(index, transform) },
                        onRemove = { viewModel.removeItem(index) }
                    )
                }
            }

            SectionCard(title = "补充信息") {
                Text("故障照选填，提交后可在待审批的采购申请中拍照补充。", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                FormTextField(
                    value = state.remark,
                    onValueChange = viewModel::onRemarkChange,
                    label = "申请说明",
                    singleLine = false,
                    minLines = 2,
                    maxLength = 1000
                )
            }
        }
    }
}

@Composable
private fun ItemEditor(
    index: Int,
    item: PurchaseApplyViewModel.ItemDraft,
    canRemove: Boolean,
    onChange: ((PurchaseApplyViewModel.ItemDraft) -> PurchaseApplyViewModel.ItemDraft) -> Unit,
    onRemove: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "物品 ${index + 1}",
                style = MaterialTheme.typography.titleSmall
            )
            if (canRemove) {
                TextButton(onClick = onRemove) { Text("删除") }
            }
        }
        Spacer(Modifier.height(4.dp))
        FormTextField(
            value = item.name,
            onValueChange = { value -> onChange { it.copy(name = value) } },
            label = "物品名称",
            required = true,
            maxLength = 100
        )
        Spacer(Modifier.height(8.dp))
        FormTextField(
            value = item.specification,
            onValueChange = { value -> onChange { it.copy(specification = value) } },
            label = "规格型号",
            required = true,
            placeholder = "没有型号时填写适用规格说明",
            maxLength = 200
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormTextField(
                value = item.quantity,
                onValueChange = { value -> onChange { it.copy(quantity = value) } },
                label = "数量",
                required = true,
                keyboardType = KeyboardType.Number,
                isError = item.quantityError != null,
                supportingText = item.quantityError,
                modifier = Modifier.weight(1f)
            )
            FormTextField(
                value = item.unit,
                onValueChange = { value -> onChange { it.copy(unit = value) } },
                label = "单位",
                placeholder = "件、个、套",
                maxLength = 20,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        FormTextField(
            value = item.purpose,
            onValueChange = { value -> onChange { it.copy(purpose = value) } },
            label = "用途（选填）",
            required = false,
            singleLine = false,
            minLines = 2,
            maxLength = 500
        )
    }
}
