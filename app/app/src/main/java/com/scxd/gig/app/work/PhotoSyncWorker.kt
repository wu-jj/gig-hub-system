package com.scxd.gig.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.scxd.gig.app.AppContainerOwner
import java.util.concurrent.TimeUnit

/**
 * 弱网暂存照片的补传。
 *
 * 需求 FE-28：只有服务器确认后的照片才计入有效凭证。
 * 现场网络经常中断，这里按网络可用性触发，失败项交由 WorkManager 退避重试；
 * 服务端明确拒绝的记录不重试，留给人工在"待同步"页处理。
 */
class PhotoSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val owner = applicationContext as? AppContainerOwner ?: return Result.failure()
        val summary = owner.container.attachmentRepository.syncPending()
        return when {
            // 未登录或无上传权限不是可重试失败，重试也不会变好。
            summary.skippedReason != null -> Result.success()
            summary.retryable > 0 -> Result.retry()
            else -> Result.success()
        }
    }

    companion object {

        private const val PERIODIC_NAME = "gig-photo-sync-periodic"
        private const val ONCE_NAME = "gig-photo-sync-once"

        private val constraints: Constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /** 周期性兜底补传；同名任务已存在时保持原计划，避免反复重排。 */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<PhotoSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** 登录成功或用户手动点"立即同步"时触发一次。 */
        fun syncNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<PhotoSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(ONCE_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
