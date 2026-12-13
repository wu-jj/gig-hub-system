package com.scxd.gig.app

import android.app.Application
import androidx.room.Room
import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.util.PhotoFiles
import com.scxd.gig.app.data.local.AppDatabase
import com.scxd.gig.app.data.local.LegacyPhotoRecovery
import com.scxd.gig.app.data.local.pendingPhotoDatabaseName
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.AuthRepository
import com.scxd.gig.app.data.repository.CatalogRepository
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.data.repository.NotificationRepository
import com.scxd.gig.app.data.repository.PurchaseRepository
import com.scxd.gig.app.data.repository.RepairRepository
import com.scxd.gig.app.data.repository.WorkbenchRepository
import com.scxd.gig.app.data.repository.WorkflowRepository
import com.scxd.gig.app.data.repository.StatisticsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * 手工依赖装配。
 *
 * 工程规模不需要引入 DI 框架：全部组件在进程内共享且无状态，构造顺序固定，
 * 用一个容器集中持有即可；Activity、ViewModel 工厂与后台 Worker 都从 [AppContainerOwner] 取。
 */
class AppContainer(private val application: Application) {

    val sessionStore = SessionStore(application)
    val apiClient = ApiClient(sessionStore)
    val photoFiles = PhotoFiles(application)

    private val photoDatabases = ConcurrentHashMap<String, AppDatabase>()

    private fun photoDatabase(baseUrl: String): AppDatabase = photoDatabases.computeIfAbsent(baseUrl) {
        Room.databaseBuilder(application, AppDatabase::class.java, pendingPhotoDatabaseName(it)).build()
    }

    val authRepository = AuthRepository(apiClient, sessionStore)
    val debugRepository = DebugRepository(apiClient)
    val repairRepository = RepairRepository(apiClient)
    val purchaseRepository = PurchaseRepository(apiClient)
    val notificationRepository = NotificationRepository(apiClient)
    val catalogRepository = CatalogRepository(apiClient)
    val workbenchRepository = WorkbenchRepository(apiClient)
    val workflowRepository = WorkflowRepository(apiClient)
    val statisticsRepository = StatisticsRepository(apiClient)
    private val legacyPhotoDatabase by lazy {
        Room.databaseBuilder(application, AppDatabase::class.java, "gig-hub.db").build()
    }

    val attachmentRepository = AttachmentRepository(
        apiClient = apiClient,
        sessionStore = sessionStore,
        photoFiles = photoFiles,
        daoFor = { baseUrl -> photoDatabase(baseUrl).pendingPhotoDao() },
        legacyDao = {
            if (application.getDatabasePath("gig-hub.db").exists()) legacyPhotoDatabase.pendingPhotoDao() else null
        },
        legacyRecovery = LegacyPhotoRecovery(application)
    )

    private val _ready = MutableStateFlow(false)

    /** 会话缓存是否已读入内存。首帧请求依赖它，界面在就绪前只显示启动占位。 */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /**
     * 读入会话缓存。
     * 读取失败不阻断启动：最坏情况是本机缓存丢失、用户需要重新登录，
     * 比卡在启动页无法操作要好。
     */
    suspend fun bootstrap() {
        runCatching { sessionStore.load() }
        _ready.value = true
    }

}

/** 持有容器的宿主；Application 实现它，Worker 与界面据此取依赖。 */
interface AppContainerOwner {
    val container: AppContainer
}
