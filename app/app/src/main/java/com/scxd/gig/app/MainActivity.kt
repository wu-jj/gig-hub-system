package com.scxd.gig.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.common.WorkshopNavy
import com.scxd.gig.app.ui.navigation.AppNavHost
import com.scxd.gig.app.ui.theme.GigHubTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 8.0 已支持深色导航按钮，但从 8.1 起才能通过窗口主题指定。
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = true
        val container = (application as GigApp).container
        setContent {
            GigHubTheme {
                val ready by container.ready.collectAsStateWithLifecycle()
                Surface(
                    // Android 15 强制透明系统栏，统一铺底后子页面只处理尚未消费的边距。
                    modifier = Modifier
                        .fillMaxSize()
                        .background(WorkshopNavy)
                        .statusBarsPadding()
                        .background(MaterialTheme.colorScheme.surface)
                        .navigationBarsPadding(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    // 会话缓存读入前不发起任何请求，否则首帧会带着空会话头被后端判 401。
                    if (ready) {
                        AppNavHost(container = container)
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            LoadingBlock("正在恢复会话…")
                        }
                    }
                }
            }
        }
    }
}
