package com.scxd.gig.app.ui.pending

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.ui.common.EmptyBlock
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.PendingPhotoCard
import com.scxd.gig.app.ui.common.SectionCard
import com.scxd.gig.app.ui.common.Tone

/**
 * 待同步照片。
 *
 * 弱网下拍的照片先落本机再上传；只有服务端确认后才算有效凭证，
 * 所以这页的条数与详情页"缺项"提示是同一套口径。
 */
@Composable
fun PendingPhotosScreen(
    viewModel: PendingPhotosViewModel,
    attachmentRepository: AttachmentRepository,
    onOpenOrder: (String, String) -> Unit,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var recovery by remember { mutableStateOf<AttachmentRepository.LegacyPhoto?>(null) }

    recovery?.let { photo ->
        AlertDialog(
            onDismissRequest = { recovery = null },
            title = { Text("确认原服务") },
            text = {
                Text("仅在确认这张照片原本属于以下服务时恢复。恢复后请在待同步列表手动重试。\n\n" +
                    photo.destination.baseUrl + "\n" + photo.record.bizNo)
            },
            confirmButton = {
                TextButton(onClick = {
                    recovery = null
                    viewModel.recoverLegacyPhoto(photo)
                }) { Text("确认恢复") }
            },
            dismissButton = {
                TextButton(onClick = { recovery = null }) { Text("取消") }
            }
        )
    }

    Scaffold(
        topBar = {
            GigTopBar(title = "待同步照片", onBack = onBack, onRefresh = viewModel::syncAll)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            if (state.message != null) {
                NoticeBanner(text = state.message!!, tone = state.messageTone)
            }

            NoticeBanner(
                text = "未确认的照片不计入有效凭证。标有“需手动重试”的照片请逐张点“重试上传”。" +
                    "已拒绝的照片请查看原因并核对原单。",
                tone = Tone.NEUTRAL
            )

            SectionCard {
                Text(
                    text = "共 ${state.records.size} 张 · 自动 ${state.automaticCount} · " +
                        "手动 ${state.manualCount} · 已拒绝 ${state.rejectedCount}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = viewModel::syncAll,
                    enabled = !state.syncing && state.automaticCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.syncing) "正在同步…" else "批量同步（${state.automaticCount} 张）")
                }
            }

            when {
                !state.loaded -> LoadingBlock()
                state.records.isEmpty() && state.legacyPhotos.isEmpty() -> EmptyBlock("没有待同步的照片")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.legacyPhotos.isNotEmpty()) {
                        item {
                            Text("旧版待恢复", style = MaterialTheme.typography.titleSmall)
                        }
                        items(state.legacyPhotos, key = { "legacy-" + it.record.clientRecordId }) { photo ->
                            LegacyPhotoCard(
                                photo = photo,
                                repository = attachmentRepository,
                                onRecover = { recovery = photo },
                                enabled = !state.recovering
                            )
                        }
                    }
                    items(state.records, key = { it.clientRecordId }) { record ->
                        PendingPhotoCard(
                            record = record,
                            enabled = !state.syncing,
                            repository = attachmentRepository,
                            onRetry = { viewModel.retry(record) },
                            onDiscard = { viewModel.discard(record) },
                            onRetake = { onOpenOrder(record.bizType, record.bizNo) },
                            retakeLabel = "去原单重拍"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegacyPhotoCard(
    photo: AttachmentRepository.LegacyPhoto,
    repository: AttachmentRepository,
    onRecover: () -> Unit,
    enabled: Boolean
) {
    var bitmap by remember(repository, photo) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(repository, photo) {
        bitmap = repository.loadLegacyBitmap(photo)
    }
    SectionCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = "旧版草稿照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp)
                )
            }
            Column {
                val record = photo.record
                Text("${Labels.attachmentBizType(record.bizType)} ${record.bizNo}")
                record.machineCode?.let { Text("机台 $it", style = MaterialTheme.typography.bodySmall) }
                Text(TimeUtil.display(record.shotAt), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onRecover, enabled = enabled) { Text("恢复到当前服务") }
            }
        }
    }
}
