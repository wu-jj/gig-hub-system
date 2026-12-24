package com.scxd.gig.app.ui.common

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.data.local.PendingPhotoEntity
import com.scxd.gig.app.data.repository.retakeReason
import com.scxd.gig.app.ui.navigation.Routes
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 拍照时确定的上传目标，返回后沿用原阶段、批次、轮次或采购版本。 */
@Serializable
data class CaptureRequest(
    val caption: String,
    val stage: String,
    val machineCode: String? = null,
    val machineLabel: String = "机台",
    val uploadMachineCode: String? = machineCode,
    val roundNo: Int? = null,
    val dispatchNo: Int? = null,
    val purchaseVersion: Int? = null,
    val relatedOriginalNo: String? = null,
    val supplementReason: String? = null,
    val ownerUserId: Long? = null,
    /** 成片后写入快门时间，页面恢复时仍沿用水印中的时间。 */
    val shotAt: String? = null
)

/** 重拍使用新快门时间和新记录号。原照编号、补拍原因、业务轮次及采购版本均不能变更。 */
internal fun PendingPhotoEntity.retakeRequest(
    userId: Long?,
    machineLabel: String = "机台",
    watermark: String? = machineCode
): CaptureRequest? {
    if (retakeReason == null || userId == null || ownerUserId != userId) return null
    if (stage == "SUPPLEMENT" && (relatedOriginalNo.isNullOrBlank() || supplementReason.isNullOrBlank())) return null
    return CaptureRequest(
        caption = "重拍" + Labels.attachmentStage(stage),
        stage = stage,
        machineCode = watermark,
        machineLabel = machineLabel,
        uploadMachineCode = machineCode,
        roundNo = roundNo,
        dispatchNo = dispatchNo,
        purchaseVersion = purchaseVersion,
        relatedOriginalNo = relatedOriginalNo,
        supplementReason = supplementReason,
        ownerUserId = userId
    )
}

private const val CAPTURE_REQUEST = "capture_request"

/** 保存拍照目标之前，清除上次返回的结果，确保一次快门只交付一个结果。 */
internal fun SavedStateHandle.prepareCapture(request: CaptureRequest) {
    this[Routes.RESULT_CAPTURED_PATH] = null
    this[CAPTURE_REQUEST] = Json.encodeToString(CaptureRequest.serializer(), request)
}

private fun SavedStateHandle.captureRequest(): CaptureRequest? =
    get<String>(CAPTURE_REQUEST)?.let { Json.decodeFromString(CaptureRequest.serializer(), it) }

/** 先补齐拍摄信息，再发布路径，避免详情页抢先消费未带时间的结果。 */
internal fun SavedStateHandle.completeCapture(path: String, shotAt: String) {
    val request = captureRequest() ?: return
    this[CAPTURE_REQUEST] = Json.encodeToString(CaptureRequest.serializer(), request.copy(shotAt = shotAt))
    this[Routes.RESULT_CAPTURED_PATH] = path
}

internal fun SavedStateHandle.consumeCapture(path: String): CaptureRequest? {
    if (get<String>(Routes.RESULT_CAPTURED_PATH) != path) return null
    val request = captureRequest()
    this[Routes.RESULT_CAPTURED_PATH] = null
    remove<String>(CAPTURE_REQUEST)
    return request
}

/** 权限、相机和上传回调共用发起页面的栈项，页面离开组合后仍能交付同一次拍摄。 */
@Composable
fun rememberPhotoCaptureLauncher(
    navController: NavHostController,
    sourceEntry: NavBackStackEntry,
    onCaptured: (String, CaptureRequest) -> Unit,
    onPermissionDenied: () -> Unit
): (CaptureRequest) -> Unit {
    val context = LocalContext.current
    val handle = sourceEntry.savedStateHandle
    val deliverPhoto = rememberUpdatedState(onCaptured)
    val permissionDenied = rememberUpdatedState(onPermissionDenied)

    fun openCamera(request: CaptureRequest) {
        if (navController.currentBackStackEntry != sourceEntry) return
        navController.navigate(Routes.capture(request.caption, request.machineCode, request.machineLabel))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            handle.captureRequest()?.let(::openCamera)
        } else {
            handle.remove<String>(CAPTURE_REQUEST)
            permissionDenied.value()
        }
    }

    LaunchedEffect(sourceEntry) {
        sourceEntry.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            handle.getStateFlow<String?>(Routes.RESULT_CAPTURED_PATH, null).filterNotNull().collect { path ->
                if (path.isNotBlank()) {
                    handle.consumeCapture(path)?.let { request -> deliverPhoto.value(path, request) }
                }
            }
        }
    }

    return { request ->
        if (navController.currentBackStackEntry == sourceEntry) {
            handle.prepareCapture(request)
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                openCamera(request)
            } else {
                permissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }
}
