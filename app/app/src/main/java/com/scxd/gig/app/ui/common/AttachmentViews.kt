package com.scxd.gig.app.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.snapshotDisplayName
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.PhotoRetry
import com.scxd.gig.app.data.repository.retryMode

/** 附件按阶段与轮次分组后的结果。 */
data class AttachmentStageGroup(
    val stage: String?,
    val roundNo: Int?,
    val items: List<AttachmentDto>
)

fun groupAttachments(attachments: List<AttachmentDto>): List<AttachmentStageGroup> =
    attachments
        .sortedWith(
            compareBy(
                { it.roundNo ?: Int.MAX_VALUE },
                { it.stage.orEmpty() },
                { it.shotAt.orEmpty() }
            )
        )
        .groupBy { it.stage to it.roundNo }
        .map { (key, items) -> AttachmentStageGroup(key.first, key.second, items) }

@Composable
fun AttachmentThumbnail(
    attachment: AttachmentDto,
    repository: AttachmentRepository,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    onClick: (() -> Unit)? = null
) {
    var bitmap by remember(attachment.attachmentNo) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(attachment.attachmentNo) {
        bitmap = attachment.attachmentNo?.let { repository.loadBitmap(it, 480) }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = Labels.attachmentStage(attachment.stage),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = Labels.attachmentStage(attachment.stage),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(4.dp)
            )
        }
    }
}

@Composable
fun AttachmentViewerDialog(
    attachment: AttachmentDto,
    repository: AttachmentRepository,
    onDismiss: () -> Unit
) {
    var bitmap by remember(attachment.attachmentNo) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(attachment.attachmentNo) { mutableStateOf(true) }

    LaunchedEffect(attachment.attachmentNo) {
        loading = true
        bitmap = attachment.attachmentNo?.let { repository.loadBitmap(it, 1600) }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Labels.attachmentStage(attachment.stage)) },
        text = {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 400.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val current = bitmap
                    when {
                        loading -> CircularProgressIndicator()
                        current != null -> Image(
                            bitmap = current.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth()
                        )

                        else -> Text(
                            text = "图片读取失败",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                LabeledValue("拍摄时间", TimeUtil.display(attachment.shotAt))
                LabeledValue("上传时间", TimeUtil.display(attachment.uploadedAt))
                LabeledValue("上传人", attachment.uploaderSnapshot.snapshotDisplayName())
                LabeledValue("机台", attachment.machineCode)
                LabeledValue("附件编号", attachment.attachmentNo)
                if (!attachment.supplementReason.isNullOrBlank()) {
                    LabeledValue("补拍原因", attachment.supplementReason)
                }
                if (!attachment.relatedOriginalNo.isNullOrBlank()) {
                    LabeledValue("原附件", attachment.relatedOriginalNo)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

/** 一组同阶段同轮次的附件。补拍入口只在允许补拍的阶段给出。 */
@Composable
fun AttachmentGroupSection(
    group: AttachmentStageGroup,
    repository: AttachmentRepository,
    onOpen: (AttachmentDto) -> Unit,
    onSupplement: ((AttachmentDto) -> Unit)? = null
) {
    val title = buildString {
        append(Labels.attachmentStage(group.stage))
        if (group.roundNo != null) {
            append(" · 第 ")
            append(group.roundNo)
            append(" 轮")
        }
        append("（")
        append(group.items.size)
        append("）")
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.items.take(4).forEach { attachment ->
                AttachmentThumbnail(
                    attachment = attachment,
                    repository = repository,
                    onClick = { onOpen(attachment) }
                )
            }
        }
        if (group.items.size > 4) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "另有 ${group.items.size - 4} 张，点击上方缩略图查看",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (onSupplement != null) {
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { onSupplement(group.items.first()) }) {
                Text("补拍")
            }
        }
    }
}

/**
 * 一条本地待同步记录。
 * 未被服务器确认的照片只显示为"待同步"，不计入有效凭证（FE-28）。
 */
@Composable
fun PendingPhotoCard(
    record: PendingPhotoEntity,
    repository: AttachmentRepository,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    enabled: Boolean = true
) {
    var bitmap by remember(record.clientRecordId, record.filePath) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(record.clientRecordId, record.filePath) {
        bitmap = repository.loadLocalBitmap(record, 480)
    }

    val retryMode = record.retryMode
    val rejected = retryMode == PhotoRetry.REJECTED

    SectionCard {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val current = bitmap
                if (current != null) {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "文件缺失",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = Labels.attachmentStage(record.stage),
                        style = MaterialTheme.typography.titleSmall
                    )
                    StatusChip(
                        text = when (retryMode) {
                            PhotoRetry.AUTOMATIC -> "待同步"
                            PhotoRetry.MANUAL -> "需手动重试"
                            PhotoRetry.REJECTED -> "服务端已拒绝"
                        },
                        tone = if (rejected) Tone.DANGER else Tone.WARNING
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${Labels.attachmentBizType(record.bizType)} ${record.bizNo}" +
                        (record.roundNo?.let { " · 第 $it 轮" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "拍摄 ${TimeUtil.display(record.shotAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!record.lastError.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = record.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!rejected) {
                        TextButton(onClick = onRetry, enabled = enabled) { Text("重试上传") }
                    }
                    TextButton(onClick = onDiscard, enabled = enabled) { Text("放弃") }
                }
            }
        }
    }
}
