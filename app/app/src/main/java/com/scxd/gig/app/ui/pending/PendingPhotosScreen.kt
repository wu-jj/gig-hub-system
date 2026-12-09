package com.scxd.gig.app.ui.pending

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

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
                text = "未确认的照片不计入有效凭证。被服务端拒绝的照片重试不会变好，" +
                    "通常是阶段、轮次或采购版本已变，需要回单据重拍或直接放弃。",
                tone = Tone.NEUTRAL
            )

            SectionCard {
                Text(
                    text = "共 ${state.records.size} 张 · 可重试 ${state.retryableCount} · " +
                        "被拒绝 ${state.rejectedCount}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = viewModel::syncAll,
                    enabled = !state.syncing && state.retryableCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.syncing) "正在同步…" else "立即同步可重试的照片")
                }
            }

            when {
                !state.loaded -> LoadingBlock()
                state.records.isEmpty() -> EmptyBlock("没有待同步的照片")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.records, key = { it.clientRecordId }) { record ->
                        PendingPhotoCard(
                            record = record,
                            repository = attachmentRepository,
                            onRetry = { viewModel.retry(record) },
                            onDiscard = { viewModel.discard(record) }
                        )
                    }
                }
            }
        }
    }
}
