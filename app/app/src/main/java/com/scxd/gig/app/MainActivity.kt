package com.scxd.gig.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scxd.gig.app.ui.common.LoadingBlock
import com.scxd.gig.app.ui.navigation.AppNavHost
import com.scxd.gig.app.ui.theme.GigHubTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as GigApp).container
        setContent {
            GigHubTheme {
                val ready by container.ready.collectAsStateWithLifecycle()
                Surface(
                    modifier = Modifier.fillMaxSize(),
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
