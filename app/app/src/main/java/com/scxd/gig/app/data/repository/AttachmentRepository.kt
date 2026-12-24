package com.scxd.gig.app.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.AttachmentSessionChanged
import com.scxd.gig.app.core.session.AttachmentUploadOwner
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.Ids
import com.scxd.gig.app.data.local.LegacyPhotoRecovery
import com.scxd.gig.app.data.local.PendingPhotoDao
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.model.AttachmentDto
import com.scxd.gig.app.core.util.PhotoFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val photoFiles: PhotoFiles,
    private val daoFor: (String) -> PendingPhotoDao,
    private val legacyDao: () -> PendingPhotoDao?,
    private val legacyRecovery: LegacyPhotoRecovery
) {

    data class LegacyPhoto(val record: PendingPhotoEntity, val destination: AttachmentUploadOwner)

    private val recoveryMutex = Mutex()
    private val transfers = PhotoTransfers()
    private val confirmations = MutableSharedFlow<PhotoConfirmation>()

    /** 只在服务端确认后通知已打开的详情页。删除、文件丢失和切换账号均不属于确认。 */
    internal val confirmedPhotos = confirmations.asSharedFlow()

    fun observeLegacyPhotos(): Flow<List<LegacyPhoto>> =
        sessionStore.legacyPhotoOwnerFlow.observeOwnedPhotos(emptyList()) { (owner, label) ->
            legacyDao()?.observeAll(owner.userId)?.map { records ->
                records.filter { it.matchesLegacyOwner(owner.userId, label) }.map { LegacyPhoto(it, owner) }
            } ?: flowOf(emptyList())
        }

    suspend fun loadLegacyBitmap(candidate: LegacyPhoto, maxSide: Int = 480): Bitmap? = withContext(Dispatchers.IO) {
        val record = ownedLegacyRecord(candidate, legacyDao() ?: return@withContext null) ?: return@withContext null
        val bitmap = readLocalBitmap(record, maxSide)
        if (sessionStore.legacyPhotoOwner?.first == candidate.destination) bitmap else {
            bitmap?.recycle()
            null
        }
    }

    suspend fun recoverLegacyPhoto(candidate: LegacyPhoto): Result<Unit> = recoveryMutex.withLock {
        val source = legacyDao() ?: return@withLock Result.failure(IllegalStateException("旧版照片已不存在"))
        val record = ownedLegacyRecord(candidate, source)
            ?: return@withLock Result.failure(IllegalStateException("当前服务或账号已切换，或旧版照片已恢复"))
        val owner = candidate.destination
        if (!File(record.filePath).isFile) {
            return@withLock Result.failure(IllegalStateException("本地照片文件缺失"))
        }
        val reserved = legacyRecovery.reserve(record.clientRecordId, owner.baseUrl)
        if (!reserved) {
            return@withLock Result.failure(IllegalStateException("该照片已确认归属其他服务，请切回原服务完成恢复"))
        }
        if (sessionStore.attachmentSessionId(owner) == null) {
            return@withLock Result.failure(IllegalStateException("当前服务或账号已切换，请切回原服务完成恢复"))
        }

        val destination = daoFor(owner.baseUrl)
        if (destination.insertRecovered(record.forManualRecovery()) == -1L &&
            destination.findById(owner.userId, record.clientRecordId)?.filePath != record.filePath) {
            return@withLock Result.failure(IllegalStateException("目标已有同编号记录，旧版照片已保留"))
        }
        source.deleteById(owner.userId, record.clientRecordId)
        Result.success(Unit)
    }

    /** 恢复复制后中断时，先清理旧引用，再允许新版记录删除共享文件。 */
    private suspend fun clearLegacyReference(record: PendingPhotoEntity, owner: AttachmentUploadOwner) {
        recoveryMutex.withLock {
            val source = legacyDao() ?: return@withLock
            val legacy = source.findById(owner.userId, record.clientRecordId) ?: return@withLock
            if (legacy.filePath == record.filePath) source.deleteById(owner.userId, record.clientRecordId)
        }
    }

    private suspend fun ownedLegacyRecord(candidate: LegacyPhoto, dao: PendingPhotoDao): PendingPhotoEntity? {
        val (owner, label) = sessionStore.legacyPhotoOwner ?: return null
        if (owner != candidate.destination) return null
        return dao.findById(owner.userId, candidate.record.clientRecordId)?.takeIf {
            it.matchesLegacyOwner(owner.userId, label) && it.filePath == candidate.record.filePath &&
                sessionStore.legacyPhotoOwner == (owner to label)
        }
    }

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
        val file: File,
        val ownerUserId: Long?,
        val baseUrl: String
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
        sessionStore.photoOwnerFlow.observeOwnedPhotos(emptyList()) { owner ->
            daoFor(owner.baseUrl).observeByBiz(owner.userId, bizType, bizNo)
        }

    fun observePendingCount(): Flow<Int> =
        sessionStore.photoOwnerFlow.observeOwnedPhotos(0) { owner ->
            daoFor(owner.baseUrl).observePendingCount(owner.userId)
        }

    fun observeAllPending(): Flow<List<PendingPhotoEntity>> =
        sessionStore.photoOwnerFlow.observeOwnedPhotos(emptyList()) { owner ->
            daoFor(owner.baseUrl).observeAll(owner.userId)
        }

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
            ownerUserId = draft.ownerUserId,
            ownerSnapshot = user?.takeIf { it.userId == draft.ownerUserId }?.displayLabel
        )
        val owner = draft.ownerUserId?.let { AttachmentUploadOwner(draft.baseUrl, it) }
        if (owner == null || sessionStore.attachmentSessionId(owner) == null) {
            return SubmitOutcome.Rejected(record, "服务或账号已切换，或无附件上传权限")
        }
        val dao = daoFor(owner.baseUrl)
        dao.upsert(record)
        return uploadRecord(record, owner, dao)
    }

    /** 手工重试一条待同步记录。 */
    suspend fun retry(record: PendingPhotoEntity): SubmitOutcome {
        val owner = sessionStore.photoOwner
            ?: return SubmitOutcome.Rejected(record, "当前账号无法读取该待同步照片")
        val dao = daoFor(owner.baseUrl)
        val owned = currentRecord(record, owner, dao)
            ?: return SubmitOutcome.Rejected(record, "当前账号无法读取该待同步照片")
        if (owned.retryMode == PhotoRetry.MANUAL && sessionStore.attachmentSessionId(owner) != null) {
            clearLegacyReference(owned, owner)
        }
        return uploadRecord(owned, owner, dao, manual = true)
    }

    /** 放弃一条本地记录并删除文件。 */
    suspend fun discard(record: PendingPhotoEntity) {
        val owner = sessionStore.photoOwner ?: return
        val dao = daoFor(owner.baseUrl)
        val owned = currentRecord(record, owner, dao) ?: return
        if (owned.syncStatus in listOf(PendingPhotoEntity.STATUS_MANUAL, PendingPhotoEntity.STATUS_REJECTED)) {
            clearLegacyReference(owned, owner)
        }
        deleteOwnedRecord(owned, owner, dao)
    }

    /**
     * 补传当前账号名下可重试的记录。
     * 只处理当前账号：退出或切换账号后，别人名下的暂存照片不会被带到自己名下上传。
     */
    suspend fun syncPending(): SyncSummary {
        val user = sessionStore.user
            ?: return SyncSummary(skippedReason = "未登录")
        val owner = sessionStore.photoOwner
            ?: return SyncSummary(skippedReason = "当前账号缺少标识")
        if (!user.hasPermission(Perm.ATTACHMENT_UPLOAD)) {
            return SyncSummary(skippedReason = "当前账号没有附件上传权限")
        }

        val dao = daoFor(owner.baseUrl)
        val rows = dao.claimable(owner.userId)
        var confirmed = 0
        var retryable = 0
        var rejected = 0
        rows.forEach { row ->
            if (sessionStore.attachmentSessionId(owner) == null) {
                return SyncSummary(skippedReason = "当前账号已切换或无附件上传权限")
            }
            when (uploadRecord(row, owner, dao)) {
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
    suspend fun loadLocalBitmap(record: PendingPhotoEntity, maxSide: Int = 800): Bitmap? = withContext(Dispatchers.IO) {
        val owner = sessionStore.photoOwner ?: return@withContext null
        val owned = currentRecord(record, owner, daoFor(owner.baseUrl)) ?: return@withContext null
        val bitmap = readLocalBitmap(owned, maxSide)
        if (sessionStore.photoOwner == owner) bitmap else {
            bitmap?.recycle()
            null
        }
    }

    private fun readLocalBitmap(record: PendingPhotoEntity, maxSide: Int): Bitmap? = runCatching {
        File(record.filePath).inputStream().use { input -> decode(input.readBytes(), maxSide) }
    }.getOrNull()

    private suspend fun currentRecord(
        record: PendingPhotoEntity,
        owner: AttachmentUploadOwner,
        dao: PendingPhotoDao
    ): PendingPhotoEntity? {
        if (owner.userId != record.ownerUserId || sessionStore.photoOwner != owner) return null
        return dao.findById(owner.userId, record.clientRecordId)?.takeIf {
            it.filePath == record.filePath && sessionStore.photoOwner == owner
        }
    }

    private suspend fun deleteOwnedRecord(
        record: PendingPhotoEntity,
        owner: AttachmentUploadOwner,
        dao: PendingPhotoDao
    ) {
        if (dao.deleteById(owner.userId, record.clientRecordId) > 0) {
            photoFiles.delete(record.filePath)
        }
    }

    private suspend fun uploadRecord(
        candidate: PendingPhotoEntity,
        owner: AttachmentUploadOwner,
        dao: PendingPhotoDao,
        manual: Boolean = false
    ): SubmitOutcome = transfers.once(owner, candidate.clientRecordId) {
        val outcome = sendRecord(candidate, owner, dao, manual)
        if (outcome is SubmitOutcome.Confirmed) {
            confirmations.emit(PhotoConfirmation(owner, candidate.bizType, candidate.bizNo, candidate.clientRecordId))
        }
        outcome
    }

    private suspend fun sendRecord(
        candidate: PendingPhotoEntity,
        owner: AttachmentUploadOwner,
        dao: PendingPhotoDao,
        manual: Boolean
    ): SubmitOutcome {
        if (sessionStore.attachmentSessionId(owner) == null) {
            return SubmitOutcome.Rejected(candidate, "服务或账号已切换，或无附件上传权限")
        }
        val record = currentRecord(candidate, owner, dao)
            ?: return SubmitOutcome.Rejected(candidate, "当前账号无法读取该待同步照片")
        // 列表或后台任务取到的快照可能已过期，以上传前回读的状态为准。
        when (record.retryMode) {
            PhotoRetry.REJECTED -> return SubmitOutcome.Rejected(record, record.lastError ?: "该照片不可重试")
            PhotoRetry.MANUAL -> if (!manual) return SubmitOutcome.Rejected(record, "请手动重试该照片")
            PhotoRetry.AUTOMATIC -> Unit
        }
        val file = File(record.filePath)
        if (!file.isFile || file.length() == 0L) {
            // 文件不可用时仍保留原阶段、批次和补拍原因，用户可从原单直接重拍。
            val message = if (file.isFile) "附件内容不能为空" else MISSING_FILE
            val status = PendingPhotoEntity.STATUS_REJECTED
            dao.markFailure(owner.userId, record.clientRecordId, status, message)
            return SubmitOutcome.Rejected(record.copy(syncStatus = status, lastError = message), message)
        }

        val result = apiData {
            apiClient.service.uploadAttachment(
                owner = owner,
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
            deleteOwnedRecord(record, owner, dao)
            return SubmitOutcome.Confirmed(attachment)
        }

        val error = result.exceptionOrNull()
        if (error?.cause is AttachmentSessionChanged) {
            return SubmitOutcome.Queued(record, "当前账号已切换，已保留原服务和账号的待同步照片")
        }
        val (status, message) = error.photoUploadFailure()
        dao.markFailure(owner.userId, record.clientRecordId, status, message)

        val updated = dao.findById(owner.userId, record.clientRecordId) ?: record
        return if (status == PendingPhotoEntity.STATUS_REJECTED) {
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

internal fun PendingPhotoEntity.matchesLegacyOwner(userId: Long, label: String): Boolean =
    ownerUserId == userId && label.isNotBlank() && ownerSnapshot == label

/** 已拒绝的旧记录保留原状态；其余必须由用户发起首次重试。 */
internal fun PendingPhotoEntity.forManualRecovery(): PendingPhotoEntity =
    if (syncStatus == PendingPhotoEntity.STATUS_REJECTED) this
    else copy(syncStatus = PendingPhotoEntity.STATUS_MANUAL)

/** 账号切换时取消旧查询，先清除旧结果，再订阅新账号的本地记录。 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <Owner : Any, T> Flow<Owner?>.observeOwnedPhotos(empty: T, query: (Owner) -> Flow<T>): Flow<T> =
    distinctUntilChanged().flatMapLatest { owner ->
        if (owner == null) flowOf(empty) else query(owner).onStart { emit(empty) }
    }
