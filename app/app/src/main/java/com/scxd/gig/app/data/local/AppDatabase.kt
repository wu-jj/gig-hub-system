package com.scxd.gig.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest

/**
 * 弱网暂存的照片。
 *
 * 需求 FE-28：本地暂存要显示待同步，只有服务器确认后才计入有效照片；
 * 补传前要先按当前权限与批次校验；clientRecordId 稳定，重传不产生重复凭证。
 * 因此这里不存"有效照片"，只存尚未被服务器确认的本地记录，
 * 已确认的照片以详情接口返回的附件列表为准。
 */
@Entity(tableName = "pending_photo")
data class PendingPhotoEntity(
    /** 本地记录号，重传保持不变；后端据此识别同一张照片。 */
    @PrimaryKey
    val clientRecordId: String,
    val bizType: String,
    val bizNo: String,
    val stage: String,
    val roundNo: Int? = null,
    val dispatchNo: Int? = null,
    val purchaseVersion: Int? = null,
    val machineCode: String? = null,
    /** 拍摄时间（设备时间），ISO-8601。 */
    val shotAt: String,
    val relatedOriginalNo: String? = null,
    val supplementReason: String? = null,
    val filePath: String,
    /** 归属账号标识；退出或切换账号后不跨账号补传，避免把别人的凭证传到自己名下。 */
    val ownerUserId: Long? = null,
    val ownerSnapshot: String? = null,
    /** PENDING 待同步 / FAILED 上传失败待重试 / REJECTED 服务端拒绝需人工处理。 */
    val syncStatus: String = STATUS_PENDING,
    val attemptCount: Int = 0,
    val lastError: String? = null,
    /** 服务器确认后的附件编号；确认后本地记录即可清理。 */
    val attachmentNo: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_FAILED = "FAILED"
        const val STATUS_REJECTED = "REJECTED"
        const val STATUS_MANUAL = "MANUAL"

        val RETRYABLE = listOf(STATUS_PENDING, STATUS_FAILED)
    }
}

@Dao
interface PendingPhotoDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PendingPhotoEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRecovered(entity: PendingPhotoEntity): Long

    @Query("SELECT * FROM pending_photo WHERE ownerUserId = :ownerUserId ORDER BY createdAt ASC")
    fun observeAll(ownerUserId: Long): Flow<List<PendingPhotoEntity>>

    @Query("SELECT * FROM pending_photo WHERE ownerUserId = :ownerUserId AND bizType = :bizType AND bizNo = :bizNo ORDER BY createdAt ASC")
    fun observeByBiz(ownerUserId: Long, bizType: String, bizNo: String): Flow<List<PendingPhotoEntity>>

    @Query("SELECT * FROM pending_photo WHERE ownerUserId = :ownerUserId AND clientRecordId = :clientRecordId LIMIT 1")
    suspend fun findById(ownerUserId: Long, clientRecordId: String): PendingPhotoEntity?

    /** 可补传的记录：只取当前登录账号名下的，避免跨账号补传。 */
    @Query(
        "SELECT * FROM pending_photo WHERE ownerUserId = :ownerUserId " +
            "AND syncStatus IN ('PENDING','FAILED') ORDER BY createdAt ASC"
    )
    suspend fun claimable(ownerUserId: Long): List<PendingPhotoEntity>

    @Query("UPDATE pending_photo SET syncStatus = :status, lastError = :error, attemptCount = attemptCount + 1 WHERE ownerUserId = :ownerUserId AND clientRecordId = :clientRecordId")
    suspend fun markFailure(ownerUserId: Long, clientRecordId: String, status: String, error: String?)

    @Query("SELECT COUNT(*) FROM pending_photo WHERE ownerUserId = :ownerUserId AND syncStatus != 'CONFIRMED'")
    fun observePendingCount(ownerUserId: Long): Flow<Int>

    @Query("DELETE FROM pending_photo WHERE ownerUserId = :ownerUserId AND clientRecordId = :clientRecordId")
    suspend fun deleteById(ownerUserId: Long, clientRecordId: String): Int
}

@Database(entities = [PendingPhotoEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pendingPhotoDao(): PendingPhotoDao
}

/** 保留未标注服务归属的旧库；各服务只打开各自的待同步照片库。 */
internal fun pendingPhotoDatabaseName(baseUrl: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(baseUrl.toByteArray(Charsets.UTF_8))
    return digest.joinToString(prefix = "gig-photos-", postfix = ".db", separator = "") { "%02x".format(it) }
}
