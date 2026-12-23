package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.data.local.PendingPhotoEntity

private const val LEGACY_UPLOAD_FAILURE = "附件上传失败，请稍后重试"
private const val SAVE_CONFLICT = "附件保存冲突，请使用原照片重试"

internal enum class PhotoRetry { AUTOMATIC, MANUAL, REJECTED }

/** 1.0.3 只保存了拒绝文案。仅允许用户逐张重试该存储故障，后台仍只取 PENDING 和 FAILED。 */
internal val PendingPhotoEntity.retryMode: PhotoRetry
    get() = when {
        syncStatus in PendingPhotoEntity.RETRYABLE -> PhotoRetry.AUTOMATIC
        syncStatus == PendingPhotoEntity.STATUS_MANUAL -> PhotoRetry.MANUAL
        syncStatus == PendingPhotoEntity.STATUS_REJECTED && lastError == LEGACY_UPLOAD_FAILURE -> PhotoRetry.MANUAL
        else -> PhotoRetry.REJECTED
    }

internal data class PhotoUploadFailure(val status: String, val message: String)

/** 新服务用 503 表示暂不可用。旧服务的 400 还包括阶段、轮次等业务拒绝，只兼容固定文案。 */
internal fun Throwable?.photoUploadFailure(): PhotoUploadFailure {
    val api = this as? ApiException
    val reason = this?.message ?: "上传失败"
    if (api == null || api.isNetwork || api.isUnauthorized || api.code == 503 ||
        (api.code == 400 && reason == LEGACY_UPLOAD_FAILURE)) {
        return PhotoUploadFailure(PendingPhotoEntity.STATUS_FAILED, reason)
    }
    // 保存冲突复用原记录号逐张核对，不让版本冲突、改派等业务拒绝进入重试队列。
    if (api.code == 409 && reason == SAVE_CONFLICT) {
        return PhotoUploadFailure(PendingPhotoEntity.STATUS_MANUAL, reason)
    }
    // 不让其他错误码的同名拒绝在下次读取时被误认为旧版存储故障。
    val rejection = if (reason == LEGACY_UPLOAD_FAILURE) "上传被拒绝（${api.code}）" else reason
    return PhotoUploadFailure(PendingPhotoEntity.STATUS_REJECTED, rejection)
}
