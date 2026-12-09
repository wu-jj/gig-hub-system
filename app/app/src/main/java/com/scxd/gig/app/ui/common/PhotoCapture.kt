package com.scxd.gig.app.ui.common

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import com.scxd.gig.app.ui.navigation.Routes
import kotlinx.coroutines.flow.filter

/**
 * 一次拍照请求。
 * caption 是页面标题；machineCode 为空表示该阶段不需要编号水印；
 * machineLabel 是水印里对编号的称呼，设备报修写"机台"，检具报修写"工位"。
 */
data class CaptureRequest(
    val caption: String,
    val machineCode: String? = null,
    val machineLabel: String = "机台"
)

/**
 * 拍照入口。
 *
 * 拍照页只负责出图和烧水印，成品路径通过 savedStateHandle 交回发起页；
 * 上传、暂存与"待同步"展示都留在发起页，这样发起页能立刻刷新附件列表。
 *
 * 用法：按钮里把 request 置成非空，权限与跳转都在这里处理。
 */
@Composable
fun PhotoCaptureHost(
    navController: NavHostController,
    request: CaptureRequest?,
    onRequestConsumed: () -> Unit,
    onCaptured: (String) -> Unit,
    onPermissionDenied: () -> Unit
) {
    val context = LocalContext.current
    val pending = remember { mutableStateOf<CaptureRequest?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val current = pending.value
        pending.value = null
        onRequestConsumed()
        when {
            granted && current != null ->
                navController.navigate(
                    Routes.capture(current.caption, current.machineCode, current.machineLabel)
                )

            !granted -> onPermissionDenied()
            else -> Unit
        }
    }

    LaunchedEffect(request) {
        val current = request ?: return@LaunchedEffect
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            onRequestConsumed()
            navController.navigate(
                Routes.capture(current.caption, current.machineCode, current.machineLabel)
            )
        } else {
            pending.value = current
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // 拍照页 popBackStack 前把成品路径写进发起页的 savedStateHandle，回到本页时取走。
    val savedStateHandle = navController.currentBackStackEntry?.savedStateHandle
    LaunchedEffect(savedStateHandle) {
        val handle = savedStateHandle ?: return@LaunchedEffect
        handle.getStateFlow<String?>(Routes.RESULT_CAPTURED_PATH, null)
            .filter { !it.isNullOrBlank() }
            .collect { path ->
                handle[Routes.RESULT_CAPTURED_PATH] = null
                onCaptured(path.orEmpty())
            }
    }
}
