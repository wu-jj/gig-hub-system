package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.session.AttachmentUploadOwner
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

/** 以服务、账号和原单定位需要回读的详情页，不能只按可能重复的业务单号通知。 */
internal data class PhotoConfirmation(
    val owner: AttachmentUploadOwner,
    val bizType: String,
    val bizNo: String,
    val clientRecordId: String
)

/** 手工重试、首次上传与后台任务同时命中同一条暂存记录时，共享一次上传及其结果。 */
internal class PhotoTransfers {
    private val active = ConcurrentHashMap<Pair<AttachmentUploadOwner, String>, CompletableDeferred<AttachmentRepository.SubmitOutcome>>()

    suspend fun once(
        owner: AttachmentUploadOwner,
        id: String,
        send: suspend () -> AttachmentRepository.SubmitOutcome
    ): AttachmentRepository.SubmitOutcome {
        val key = owner to id
        val task = CompletableDeferred<AttachmentRepository.SubmitOutcome>()
        active.putIfAbsent(key, task)?.let { return it.await() }
        return try {
            send().also { task.complete(it) }
        } catch (failure: Throwable) {
            task.completeExceptionally(failure)
            throw failure
        } finally {
            active.remove(key, task)
        }
    }
}
