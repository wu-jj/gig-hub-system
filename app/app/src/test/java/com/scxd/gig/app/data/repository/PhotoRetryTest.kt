package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.ApiEnvelope
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.ui.pending.PendingPhotosViewModel
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import retrofit2.Response

class PhotoRetryTest {
    private val storageError = "附件上传失败，请稍后重试"
    private val record = PendingPhotoEntity(
        clientRecordId = "photo-1", bizType = "DEBUG", bizNo = "D1", stage = "STATION",
        roundNo = 2, dispatchNo = 3, shotAt = "2026-12-11T12:00:00", filePath = "photo.jpg", ownerUserId = 8
    )

    @Test
    fun `新旧服务的存储故障均留在自动补传队列`() = runBlocking {
        for ((code, message) in listOf(400 to storageError, 503 to "存储服务暂不可用")) {
            val result = apiData { Response.success(ApiEnvelope<AttachmentDto>(code, message)) }
            val failure = result.exceptionOrNull().photoUploadFailure()
            assertEquals(PendingPhotoEntity.STATUS_FAILED, failure.status)
            assertEquals(message, failure.message)
            assertEquals(PhotoRetry.AUTOMATIC, record.copy(syncStatus = failure.status, lastError = failure.message).retryMode)
        }
    }

    @Test
    fun `非成功响应区分存储不可用和指定原照片重试的保存冲突`() = runBlocking {
        val conflict = "附件保存冲突，请使用原照片重试"
        for ((code, reason, mode) in listOf(
            Triple(503, storageError, PhotoRetry.AUTOMATIC),
            Triple(409, conflict, PhotoRetry.MANUAL),
            Triple(403, conflict, PhotoRetry.REJECTED)
        )) {
            val body = """{"code":$code,"message":"$reason"}""".toResponseBody()
            val result = apiData { Response.error<ApiEnvelope<AttachmentDto>>(code, body) }
            val failure = result.exceptionOrNull().photoUploadFailure()
            assertEquals(reason, failure.message)
            assertEquals(mode, record.copy(syncStatus = failure.status, lastError = failure.message).retryMode)
        }
    }

    @Test
    fun `只有精确匹配的旧拒绝记录可手动重试且不进入批量同步`() {
        val old = record.copy(syncStatus = PendingPhotoEntity.STATUS_REJECTED, lastError = storageError)
        assertEquals(PhotoRetry.MANUAL, old.retryMode)
        assertFalse(old.syncStatus in PendingPhotoEntity.RETRYABLE)
        for (reason in listOf(null, "轮次已变", "$storageError。", "照片未同步：$storageError")) {
            assertEquals(PhotoRetry.REJECTED, old.copy(lastError = reason).retryMode)
        }
        val state = PendingPhotosViewModel.UiState(records = listOf(
            old, record.copy(clientRecordId = "photo-2"),
            old.copy(clientRecordId = "photo-3", lastError = "阶段已变"),
            record.copy(clientRecordId = "photo-4").forManualRecovery()
        ))
        assertEquals(1, state.automaticCount)
        assertEquals(2, state.manualCount)
        assertEquals(1, state.rejectedCount)
    }

    @Test
    fun `网关临时故障可补传，旧版未知异常和请求解析失败只允许原记录手动重试`() {
        val legacy = record.copy(syncStatus = PendingPhotoEntity.STATUS_REJECTED)
        for (code in listOf(408, 429, 500, 502, 503, 504)) {
            val reason = "请求失败（$code）"
            val failure = ApiException(code, reason).photoUploadFailure()
            assertEquals(PendingPhotoEntity.STATUS_FAILED, failure.status)
            assertEquals(PhotoRetry.MANUAL, legacy.copy(lastError = reason).retryMode)
        }
        for (reason in listOf("系统未知异常，请联系管理员。", "附件上传请求解析失败，请保留原图重试，若仍失败请联系管理员")) {
            val failure = ApiException(400, reason).photoUploadFailure()
            assertEquals(PendingPhotoEntity.STATUS_MANUAL, failure.status)
            assertEquals(PhotoRetry.MANUAL, legacy.copy(lastError = reason).retryMode)
            val denied = ApiException(403, reason).photoUploadFailure()
            assertEquals(PhotoRetry.REJECTED, legacy.copy(lastError = denied.message).retryMode)
        }
    }

    @Test
    fun `仅文件超限损坏等明确的文件问题允许重拍，不改变账号派次或阶段拒绝`() {
        val rejected = record.copy(syncStatus = PendingPhotoEntity.STATUS_REJECTED)
        for (code in listOf(413, 415)) {
            val (status, message) = ApiException(code, "请求失败（$code）").photoUploadFailure()
            assertEquals(PendingPhotoEntity.STATUS_REJECTED, status)
            assertEquals(true, rejected.copy(lastError = message).retakeReason?.contains("重新拍摄"))
        }
        for (reason in listOf("文件超出服务端允许的大小", "仅支持图片格式的附件", "附件内容不能为空", MISSING_FILE)) {
            assertEquals(true, rejected.copy(lastError = reason).retakeReason?.contains("重新拍摄"))
        }
        for (reason in listOf("版本冲突", "阶段已变", "请求失败（409）", "系统未知异常，请联系管理员。")) {
            assertEquals(null, rejected.copy(lastError = reason).retakeReason)
        }
    }

    @Test
    fun `权限阶段版本和文件大小拒绝在持久化后仍不能重试`() {
        for ((code, reason) in listOf(
            400 to "该阶段不可上传", 400 to "$storageError。", 403 to "无权限",
            409 to "版本冲突", 413 to "文件过大", 403 to storageError, 409 to storageError
        )) {
            val failure = ApiException(code, reason).photoUploadFailure()
            assertEquals(PendingPhotoEntity.STATUS_REJECTED, failure.status)
            assertEquals(PhotoRetry.REJECTED, record.copy(syncStatus = failure.status, lastError = failure.message).retryMode)
        }
    }
}
