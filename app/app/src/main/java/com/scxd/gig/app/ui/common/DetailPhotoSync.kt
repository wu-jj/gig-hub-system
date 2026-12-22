package com.scxd.gig.app.ui.common

import com.scxd.gig.app.core.session.AttachmentUploadOwner
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.AttachmentRepository.SubmitOutcome
import com.scxd.gig.app.data.repository.PhotoConfirmation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** 三类详情页共用的照片交互状态，更新照片时保留当前单据和其他业务字段。 */
interface DetailPhotoPage<S> {
    val pendingPhotos: List<PendingPhotoEntity>
    val loading: Boolean
    val submitting: Boolean
    val uploading: Boolean
    val message: String?
    val messageTone: Tone

    fun updatePhotos(
        records: List<PendingPhotoEntity> = pendingPhotos,
        busy: Boolean = uploading,
        text: String? = message,
        tone: Tone = messageTone
    ): S
}

/** 排队提示绑定本地记录；主动放弃或后台处理后仅清理对应提示，保留其他业务反馈。 */
internal class PhotoFeedback {
    private var queuedId: String? = null

    fun result(outcome: SubmitOutcome): Pair<String, Tone> {
        queuedId = (outcome as? SubmitOutcome.Queued)?.record?.clientRecordId
        return when (outcome) {
            is SubmitOutcome.Confirmed -> "照片已同步，服务端已确认" to Tone.SUCCESS
            is SubmitOutcome.Queued -> QUEUED to Tone.WARNING
            is SubmitOutcome.Rejected -> "照片未同步：${outcome.message}" to Tone.DANGER
        }
    }

    fun pending(records: List<PendingPhotoEntity>, message: String?): String? {
        if (message != QUEUED) return message
        val record = records.firstOrNull { it.clientRecordId == queuedId } ?: return null
        return message.takeIf { record.syncStatus in PendingPhotoEntity.RETRYABLE }
    }

    private companion object {
        const val QUEUED = "照片已暂存本机，等待同步"
    }
}

/** 按原拍摄目标生成上传草稿，缺少快门时间时不能用同步时间冒充拍摄时间。 */
internal fun CaptureRequest.toPhotoDraft(
    path: String, type: String, number: String, baseUrl: String
): AttachmentRepository.PhotoDraft? {
    val capturedAt = shotAt?.takeIf { it.isNotBlank() } ?: return null
    return AttachmentRepository.PhotoDraft(
        bizType = type, bizNo = number, stage = stage,
        roundNo = roundNo, dispatchNo = dispatchNo, purchaseVersion = purchaseVersion,
        machineCode = uploadMachineCode, relatedOriginalNo = relatedOriginalNo,
        supplementReason = supplementReason, shotAt = capturedAt, file = File(path),
        ownerUserId = ownerUserId, baseUrl = baseUrl
    )
}

/** 本机队列仅用于显示待同步状态，只有当前账号当前原单的确认事件才触发详情回读。 */
internal class DetailPhotoSync<S : DetailPhotoPage<S>>(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<S>,
    private val repository: AttachmentRepository,
    private val session: SessionStore,
    private val type: String,
    private val number: String,
    private val reload: () -> Unit
) {
    private val owner = session.photoOwner
    private val baseUrl = session.baseUrl
    private val feedback = PhotoFeedback()
    private val refresh = PhotoRefresh(owner, type, number)

    init {
        scope.launch {
            repository.observePending(type, number).collect { rows ->
                val records = if (owner == session.photoOwner) rows else emptyList()
                state.update { it.updatePhotos(records = records, text = feedback.pending(records, it.message)) }
            }
        }
        scope.launch {
            repository.confirmedPhotos.collect { event ->
                refresh.confirm(event, session.photoOwner)
            }
        }
        // 回读期间新到的多张确认合并到下一次。写操作或拍照仍在进行时不抢先刷新。
        scope.launch {
            combine(refresh.pending, state) { _, _ -> Unit }.collect {
                if (refresh.canReload(state.value, session.photoOwner)) reload()
            }
        }
    }

    /** 常规刷新亦覆盖此前已确认的照片，避免相同确认再触发一次回读。 */
    fun loadingStarted() {
        refresh.loadingStarted()
    }

    private fun idle(): Boolean = state.value.let { !it.loading && !it.submitting && !it.uploading }

    fun upload(path: String, capture: CaptureRequest) {
        val draft = capture.toPhotoDraft(path, type, number, baseUrl)
        if (draft == null) {
            state.update { it.updatePhotos(text = "照片缺少拍摄时间，请重新拍摄", tone = Tone.DANGER) }
            return
        }
        // 从相机返回可能同时触发 ON_RESUME 刷新，不能因详情正在读取而丢失快门结果。
        transfer { repository.submit(draft) }
    }

    fun retry(record: PendingPhotoEntity) {
        if (idle() && owns(record)) transfer { repository.retry(record) }
    }

    fun discard(record: PendingPhotoEntity) {
        if (idle() && owns(record)) scope.launch { repository.discard(record) }
    }

    private fun owns(record: PendingPhotoEntity): Boolean =
        owner != null && owner == session.photoOwner && record.ownerUserId == owner.userId &&
            record.bizType == type && record.bizNo == number && record in state.value.pendingPhotos

    private fun transfer(send: suspend () -> SubmitOutcome) {
        if (state.value.uploading || state.value.submitting) return
        state.update { it.updatePhotos(busy = true, text = null) }
        scope.launch {
            try {
                val (message, tone) = feedback.result(send())
                state.update {
                    // Room 可能比上传协程更早收到后台处理完成的删除事件，不能重新挂出过期的排队提示。
                    val text = if (owner == session.photoOwner) feedback.pending(it.pendingPhotos, message) else null
                    it.updatePhotos(busy = false, text = text, tone = tone)
                }
            } catch (cancelled: CancellationException) {
                state.update { it.updatePhotos(busy = false) }
                throw cancelled
            } catch (failure: Exception) {
                state.update { it.updatePhotos(busy = false, text = "照片处理失败，请检查待同步记录", tone = Tone.DANGER) }
            }
        }
    }
}

/** 写入期间只记一次待回读，实际回读开始时消耗；同编号跨账号或跨服务的事件不能触发。 */
internal class PhotoRefresh(
    private val owner: AttachmentUploadOwner?,
    private val type: String,
    private val number: String
) {
    val pending = MutableStateFlow(false)

    fun confirm(event: PhotoConfirmation, current: AttachmentUploadOwner?) {
        if (event.owner == owner && current == owner && event.bizType == type && event.bizNo == number) {
            pending.value = true
        }
    }

    fun canReload(page: DetailPhotoPage<*>, current: AttachmentUploadOwner?): Boolean =
        pending.value && owner == current && !page.loading && !page.submitting && !page.uploading

    fun loadingStarted() {
        pending.value = false
    }
}
