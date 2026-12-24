package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.data.local.PendingPhotoEntity

private const val LEGACY_UPLOAD_FAILURE = "附件上传失败，请稍后重试"
private const val SAVE_CONFLICT = "附件保存冲突，请使用原照片重试"
private const val PARSE_FAILURE = "附件上传请求解析失败，请保留原图重试，若仍失败请联系管理员"
private const val TOO_LARGE = "照片超出上传大小限制，请重新拍摄"
private const val UNSUPPORTED = "照片格式不受支持，请重新拍摄"
internal const val MISSING_FILE = "本地照片文件已丢失，请重新拍摄"
private val legacyServerError = Regex("请求失败（(?:5[0-9]{2}|408|429)）")

internal enum class PhotoRetry { AUTOMATIC, MANUAL, REJECTED }

/** 旧版只保存错误文案，精确匹配已知临时故障，避免把改派、权限或轮次拒绝送入后台队列。 */
private fun String?.allowsOriginalRetry(): Boolean = this != null && (
    this == LEGACY_UPLOAD_FAILURE || this == PARSE_FAILURE ||
        this == "系统未知异常，请联系管理员。" || this == "系统未知异常，请联系管理员" ||
        legacyServerError.matches(this)
    )

internal val PendingPhotoEntity.retryMode: PhotoRetry
    get() = when {
        syncStatus in PendingPhotoEntity.RETRYABLE -> PhotoRetry.AUTOMATIC
        syncStatus == PendingPhotoEntity.STATUS_MANUAL -> PhotoRetry.MANUAL
        syncStatus == PendingPhotoEntity.STATUS_REJECTED && lastError.allowsOriginalRetry() -> PhotoRetry.MANUAL
        else -> PhotoRetry.REJECTED
    }

/** 仅文件本身不可用才建议重拍。业务状态拒绝必须先核对原单，不能靠换张图片绕过。 */
internal val PendingPhotoEntity.retakeReason: String?
    get() = if (retryMode != PhotoRetry.REJECTED) null else when (lastError) {
        TOO_LARGE, "文件超出服务端允许的大小", "文件过大", "请求失败（413）" -> TOO_LARGE
        UNSUPPORTED, "仅支持图片格式的附件", "请求失败（415）" -> UNSUPPORTED
        "附件内容不能为空" -> "照片内容为空，请重新拍摄"
        "拍摄时间不能为空", "拍摄时间格式不正确，请使用 ISO-8601 时间格式" -> "照片拍摄时间无效，请重新拍摄"
        MISSING_FILE -> MISSING_FILE
        else -> null
    }

internal data class PhotoUploadFailure(val status: String, val message: String)

/** 网络、网关和服务临时不可用时复用原记录号和原文件。未知业务错误仅允许用户逐张核对重试。 */
internal fun Throwable?.photoUploadFailure(): PhotoUploadFailure {
    val api = this as? ApiException
    val reason = this?.message ?: "上传失败"
    if (api == null || api.isNetwork || api.isUnauthorized || api.code in 500..599 ||
        api.code == 408 || api.code == 429 || (api.code == 400 && reason == LEGACY_UPLOAD_FAILURE)) {
        return PhotoUploadFailure(PendingPhotoEntity.STATUS_FAILED, reason)
    }
    if ((api.code == 409 && reason == SAVE_CONFLICT) || (api.code == 400 && reason.allowsOriginalRetry())) {
        return PhotoUploadFailure(PendingPhotoEntity.STATUS_MANUAL, reason)
    }
    // 其他错误码即使返回旧版临时故障文案，持久化后仍须保留拒绝语义。
    val rejection = when {
        api.code == 413 -> TOO_LARGE
        api.code == 415 -> UNSUPPORTED
        reason.allowsOriginalRetry() -> "上传被拒绝（${api.code}）"
        else -> reason
    }
    return PhotoUploadFailure(PendingPhotoEntity.STATUS_REJECTED, rejection)
}
