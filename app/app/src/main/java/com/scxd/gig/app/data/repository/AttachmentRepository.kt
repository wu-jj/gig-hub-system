package com.scxd.gig.app.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.data.local.PendingPhotoDao
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.core.util.PhotoFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/**
 * 照片与附件。
 *
 * 需求 FE-22 / FE-28 的落点：
 * - 上传成功且服务器确认后才算有效凭证，未确认的只显示为"待同步"，不计入工位照/产品照齐全判断；
 * - 弱网或服务不可达时保留本地记录与文件，由 [PhotoSyncWorker] 补传；
 * - 补传只针对当前登录账号名下的记录，并在补传前重新校验上传权限；
 * - 轮次、批次与采购版本在拍摄时就固化进本地记录，补传时由服务端按当前单据再校验一次；
 * - clientRecordId 稳定，重传不产生重复凭证。
 */
class AttachmentRepository(
    private val apiClient: ApiClient,
    private val sessionStore: SessionStore,
    private val dao: PendingPhotoDao,
    private val photoFiles: PhotoFiles
) {

    /** 拍摄后待提交的照片。 */
    data class PhotoDraft(
        val bizType: String,
        val bizNo: String,
        val stage: String,
        val roundNo: Int? = null,
        val dispatchNo: Int? = null,
        val purchaseVersion: Int? = null,
        val machineCode: String? = null,
        val shotAt: String,
        val relatedOriginalNo: String? = null,
        val supplementReason: String? = null,
        val file: File
    )

    sealed interface SubmitOutcome {
        /** 服务器已确认，可计入有效照片。 */
        data class Confirmed(val attachment: AttachmentDto) : SubmitOutcome

        /** 网络或服务不可达，已留本地待同步。 */
        data class Queued(val record: PendingPhotoEntity, val reason: String) : SubmitOutcome

        /** 服务端明确拒绝（权限、阶段、批次或版本不符），保留本地资料并给出原因。 */
        data class Rejected(val record: PendingPhotoEntity, val message: String) : SubmitOutcome
    }

    data class SyncSummary(
        val total: Int = 0,
        val confirmed: Int = 0,
        val retryable: Int = 0,
        val rejected: Int = 0,
        val skippedReason: String? = null
    )

    fun observePending(bizType: String, bizNo: String): Flow<List<PendingPhotoEntity>> =
        dao.observeByBiz(bizType, bizNo)

    fun observePendingCount(): Flow<Int> = dao.observePendingCount()

    fun observeAllPending(): Flow<List<PendingPhotoEntity>> = dao.observeAll()

    /**
     * 提交一张照片。
     * 先落本地记录再上传：上传中途崩溃也不会丢凭证，重启后可由补传任务接管。
     */
    suspend fun submit(draft: PhotoDraft): SubmitOutcome {
        val user = sessionStore.user
        val record = PendingPhotoEntity(
            clientRecordId = Ids.clientRecordId(),
            bizType = draft.bizType,
            bizNo = draft.bizNo,
            stage = draft.stage,
            roundNo = draft.roundNo,
            dispatchNo = draft.dispatchNo,
            purchaseVersion = draft.purchaseVersion,
            machineCode = draft.machineCode,
            shotAt = draft.shotAt,
            relatedOriginalNo = draft.relatedOriginalNo,
            supplementReason = draft.supplementReason,
            filePath = draft.file.absolutePath,
            ownerUserId = user?.userId,
            ownerSnapshot = user?.displayLabel
        )
        dao.upsert(record)
        return uploadRecord(record)
    }

    /** 手工重试一条待同步记录。 */
    suspend fun retry(record: PendingPhotoEntity): SubmitOutcome = uploadRecord(record)

    /** 放弃一条本地记录并删除文件。 */
    suspend fun discard(record: PendingPhotoEntity) {
        dao.delete(record)
        photoFiles.delete(record.filePath)
    }

    /**
     * 补传当前账号名下可重试的记录。
     * 只处理当前账号：退出或切换账号后，别人名下的暂存照片不会被带到自己名下上传。
     */
    suspend fun syncPending(): SyncSummary {
        val user = sessionStore.user
            ?: return SyncSummary(skippedReason = "未登录")
        val userId = user.userId
            ?: return SyncSummary(skippedReason = "当前账号缺少标识")
        if (!user.hasPermission(Perm.ATTACHMENT_UPLOAD)) {
            return SyncSummary(skippedReason = "当前账号没有附件上传权限")
        }

        val rows = dao.claimable(userId)
        var confirmed = 0
        var retryable = 0
        var rejected = 0
        rows.forEach { row ->
            when (uploadRecord(row)) {
                is SubmitOutcome.Confirmed -> confirmed++
                is SubmitOutcome.Queued -> retryable++
                is SubmitOutcome.Rejected -> rejected++
            }
        }
        return SyncSummary(rows.size, confirmed, retryable, rejected)
    }

    suspend fun list(
        bizType: String,
        bizNo: String,
        stage: String? = null,
        roundNo: Int? = null
    ): Result<List<AttachmentDto>> =
        apiData { apiClient.service.attachmentList(bizType, bizNo, stage, roundNo) }

    /** 走鉴权流读取图片内容；内容接口需要 Authorization 头，不能直接用链接加载。 */
    suspend fun loadBitmap(attachmentNo: String, maxSide: Int = 1600): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val response = apiClient.service.attachmentContent(attachmentNo)
            if (!response.isSuccessful) return@runCatching null
            val body = response.body() ?: return@runCatching null
            body.byteStream().use { input ->
                val bytes = input.readBytes()
                decode(bytes, maxSide)
            }
        }.getOrNull()
    }

    /** 读取本地暂存照片，用于待同步列表的缩略图。 */
    suspend fun loadLocalBitmap(path: String, maxSide: Int = 800): Bitmap? = withContext(Dispatchers.IO) {
        if (!photoFiles.exists(path)) return@withContext null
        runCatching {
            File(path).inputStream().use { input -> decode(input.readBytes(), maxSide) }
        }.getOrNull()
    }

    private suspend fun uploadRecord(record: PendingPhotoEntity): SubmitOutcome {
        val file = File(record.filePath)
        if (!file.exists()) {
            dao.delete(record)
            return SubmitOutcome.Rejected(record, "本地照片文件已丢失，请重新拍摄")
        }

        val result = apiData {
            apiClient.service.uploadAttachment(
                bizType = text(record.bizType),
                bizNo = text(record.bizNo),
                stage = text(record.stage),
                roundNo = record.roundNo?.let { text(it.toString()) },
                dispatchNo = record.dispatchNo?.let { text(it.toString()) },
                purchaseVersion = record.purchaseVersion?.let { text(it.toString()) },
                machineCode = record.machineCode?.let { text(it) },
                shotAt = text(record.shotAt),
                relatedOriginalNo = record.relatedOriginalNo?.let { text(it) },
                supplementReason = record.supplementReason?.let { text(it) },
                clientRecordId = text(record.clientRecordId),
                file = MultipartBody.Part.createFormData(
                    "file",
                    file.name,
                    file.asRequestBody(IMAGE_MEDIA_TYPE)
                )
            )
        }

        val attachment = result.getOrNull()
        if (attachment != null) {
            // 服务器确认后本地记录与文件即可释放；后续以详情接口返回的附件列表为准。
            dao.delete(record)
            photoFiles.delete(record.filePath)
            return SubmitOutcome.Confirmed(attachment)
        }

        val error = result.exceptionOrNull()
        val apiError = error as? ApiException
        val message = error?.message ?: "上传失败"

        // 权限、阶段、轮次、批次或版本被服务端拒绝属于确定性失败，重试不会变好，标记出来交给人工处理。
        val definite = apiError != null && !apiError.isNetwork && !apiError.isUnauthorized
        val status = if (definite) PendingPhotoEntity.STATUS_REJECTED else PendingPhotoEntity.STATUS_FAILED
        dao.markFailure(record.clientRecordId, status, message)

        val updated = dao.findById(record.clientRecordId) ?: record
        return if (definite) {
            SubmitOutcome.Rejected(updated, message)
        } else {
            SubmitOutcome.Queued(updated, message)
        }
    }

    private fun decode(bytes: ByteArray, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        val sample = if (longest <= maxSide || longest <= 0) 1 else (longest / maxSide).coerceAtLeast(1)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun text(value: String): RequestBody = value.toRequestBody(TEXT_MEDIA_TYPE)

    private companion object {
        val TEXT_MEDIA_TYPE = "text/plain".toMediaType()

        // 后端只接受 image/*，端侧统一输出 JPEG。
        val IMAGE_MEDIA_TYPE = "image/jpeg".toMediaType()
    }
}
