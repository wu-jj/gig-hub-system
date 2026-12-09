package com.scxd.gig.app

import android.app.Application
import com.scxd.gig.app.work.PhotoSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GigApp : Application(), AppContainerOwner {

    override val container: AppContainer by lazy { AppContainer(this) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            container.bootstrap()
            // 会话恢复后再注册兜底补传；未登录时补传任务会直接跳过，不产生无效请求。
            PhotoSyncWorker.schedule(this@GigApp)
        }
    }
}
