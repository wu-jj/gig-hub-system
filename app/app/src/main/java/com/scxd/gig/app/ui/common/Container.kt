package com.scxd.gig.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.scxd.gig.app.AppContainer
import com.scxd.gig.app.AppContainerOwner

/** 界面取依赖容器；只依赖 Application，不随 Activity 重建而重新创建。 */
@Composable
fun rememberAppContainer(): AppContainer {
    val context = LocalContext.current
    return remember(context) {
        (context.applicationContext as AppContainerOwner).container
    }
}

/**
 * ViewModel 工厂。
 * 不引入 DI 框架，工厂在界面层显式声明依赖，容器只做装配。
 */
fun <VM : ViewModel> containerFactory(
    container: AppContainer,
    create: (AppContainer) -> VM
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = create(container) as T
}
