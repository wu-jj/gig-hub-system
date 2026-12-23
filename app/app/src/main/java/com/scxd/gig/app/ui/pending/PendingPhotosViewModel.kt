package com.scxd.gig.app.ui.pending

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.PhotoRetry
import com.scxd.gig.app.data.repository.retryMode
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 本机待同步照片。
 *
 * 这页只管"还没被服务端确认"的凭证：网络恢复后补传、被服务端拒绝的由人决定重拍还是放弃。
 * 已确认的照片不在这里，它们以各单据详情返回的附件列表为准。
 */
class PendingPhotosViewModel(
    private val attachmentRepository: AttachmentRepository
) : ViewModel() {

    data class UiState(
        val records: List<PendingPhotoEntity> = emptyList(),
        val legacyPhotos: List<AttachmentRepository.LegacyPhoto> = emptyList(),
        val recovering: Boolean = false,
        val loaded: Boolean = false,
        val syncing: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO
    ) {
        val automaticCount: Int
            get() = records.count { it.retryMode == PhotoRetry.AUTOMATIC }

        val manualCount: Int
            get() = records.count { it.retryMode == PhotoRetry.MANUAL }

        val rejectedCount: Int
            get() = records.count { it.retryMode == PhotoRetry.REJECTED }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            attachmentRepository.observeLegacyPhotos().collect { legacyPhotos ->
                _state.update { it.copy(legacyPhotos = legacyPhotos) }
            }
        }
        viewModelScope.launch {
            attachmentRepository.observeAllPending().collect { records ->
                _state.update { it.copy(records = records, loaded = true) }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    /** 补传当前账号名下可重试的记录；服务端明确拒绝的不重试。 */
    fun syncAll() {
        if (_state.value.syncing) return
        viewModelScope.launch {
            _state.update { it.copy(syncing = true, message = null) }
            val summary = attachmentRepository.syncPending()
            val (text, tone) = when {
                summary.skippedReason != null -> summary.skippedReason to Tone.WARNING
                summary.total == 0 -> "没有可批量同步的照片" to Tone.NEUTRAL
                summary.confirmed == summary.total ->
                    "已同步 ${summary.confirmed} 张，全部经服务端确认" to Tone.SUCCESS

                summary.rejected > 0 ->
                    "确认 ${summary.confirmed} 张，仍有 ${summary.retryable} 张待重试、" +
                        "${summary.rejected} 张被服务端拒绝" to Tone.WARNING

                else -> "确认 ${summary.confirmed} 张，仍有 ${summary.retryable} 张待重试" to Tone.WARNING
            }
            _state.update { it.copy(syncing = false, message = text, messageTone = tone) }
        }
    }

    fun retry(record: PendingPhotoEntity) {
        if (_state.value.syncing) return
        viewModelScope.launch {
            _state.update { it.copy(syncing = true, message = null) }
            val (text, tone) = when (val outcome = attachmentRepository.retry(record)) {
                is AttachmentRepository.SubmitOutcome.Confirmed ->
                    "照片已上传并经服务端确认" to Tone.SUCCESS

                is AttachmentRepository.SubmitOutcome.Queued ->
                    "仍未同步：${outcome.reason}" to Tone.WARNING

                is AttachmentRepository.SubmitOutcome.Rejected ->
                    "照片未同步：${outcome.message}" to Tone.DANGER
            }
            _state.update { it.copy(syncing = false, message = text, messageTone = tone) }
        }
    }

    fun recoverLegacyPhoto(photo: AttachmentRepository.LegacyPhoto) {
        if (_state.value.recovering) return
        viewModelScope.launch {
            _state.update { it.copy(recovering = true, message = null) }
            val result = try {
                attachmentRepository.recoverLegacyPhoto(photo)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            _state.update {
                it.copy(
                    recovering = false,
                    message = if (result.isSuccess) {
                        if (photo.record.retryMode == PhotoRetry.REJECTED) {
                            "已恢复到当前服务，照片保留原拒绝状态"
                        } else {
                            "已恢复到当前服务，请在列表中手动重试"
                        }
                    } else {
                        result.exceptionOrNull()?.message ?: "恢复失败，请重试"
                    },
                    messageTone = if (result.isSuccess) Tone.SUCCESS else Tone.WARNING
                )
            }
        }
    }

    fun discard(record: PendingPhotoEntity) {
        viewModelScope.launch { attachmentRepository.discard(record) }
    }
}
