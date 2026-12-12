package com.scxd.gig.app.ui.camera

import android.graphics.BitmapFactory
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.scxd.gig.app.core.util.PhotoFiles
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.core.util.Watermark
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.common.NoticeBanner
import com.scxd.gig.app.ui.common.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 拍照页。
 *
 * 只负责出图与烧水印，上传由发起页完成：发起页拿到成品路径后立即上传，
 * 上传失败也能立刻展示"待同步"，照片不会因为离开页面而丢。
 */
@Composable
fun CaptureScreen(
    caption: String,
    machineCode: String?,
    machineLabel: String = "机台",
    photoFiles: PhotoFiles,
    onCaptured: (String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(previewView, lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null

        future.addListener({
            val bound = runCatching { future.get() }.getOrNull()
            if (bound == null) {
                error = "相机启动失败，请返回后重试"
                return@addListener
            }
            provider = bound

            val preview = Preview.Builder().build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            val binding = runCatching {
                bound.unbindAll()
                bound.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
            }
            if (binding.isSuccess) {
                imageCapture = capture
            } else {
                error = "相机启动失败：${binding.exceptionOrNull()?.message.orEmpty()}"
            }
        }, executor)

        onDispose { provider?.unbindAll() }
    }

    fun takePhoto() {
        val capture = imageCapture ?: return
        if (capturing) return
        capturing = true
        error = null

        val raw = photoFiles.newCaptureFile("raw")
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(raw).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                burnWatermark(raw, photoFiles, caption, machineCode, machineLabel)
                            }
                        }
                        result.fold(
                            onSuccess = { path ->
                                capturing = false
                                onCaptured(path)
                            },
                            onFailure = { throwable ->
                                capturing = false
                                photoFiles.deleteQuietly(raw)
                                error = "照片处理失败：${throwable.message.orEmpty()}"
                            }
                        )
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    capturing = false
                    photoFiles.deleteQuietly(raw)
                    error = "拍摄失败：${exception.message.orEmpty()}"
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        GigTopBar(title = caption.ifBlank { "拍照" }, onBack = onCancel)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

            if (error != null) {
                NoticeBanner(
                    text = error!!,
                    tone = Tone.DANGER,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(14.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = when {
                        capturing -> "正在处理照片…"
                        machineCode.isNullOrBlank() -> "水印将包含时间"
                        else -> "水印将包含时间与${machineLabel}号 $machineCode"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White
                )
                val ready = imageCapture != null && !capturing
                Surface(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .clickable(enabled = ready, role = Role.Button, onClick = ::takePhoto)
                        .semantics { contentDescription = "拍照快门" },
                    shape = CircleShape,
                    color = if (ready) Color.White else Color.Gray
                ) {}
            }
        }
    }
}

/** 解码原图、烧水印、另存成品，返回成品绝对路径。 */
private fun burnWatermark(
    raw: File,
    photoFiles: PhotoFiles,
    caption: String,
    machineCode: String?,
    machineLabel: String
): String {
    val source = BitmapFactory.decodeFile(raw.absolutePath)
        ?: throw IllegalStateException("照片解码失败")

    val lines = listOfNotNull(
        caption.takeIf { it.isNotBlank() },
        machineCode?.takeIf { it.isNotBlank() }?.let { "$machineLabel $it" },
        "时间 ${TimeUtil.display(TimeUtil.nowIso())}"
    )

    val marked = Watermark.apply(source, lines)
    val target = photoFiles.newCaptureFile("shot")
    photoFiles.save(marked, target)

    if (marked !== source) source.recycle()
    marked.recycle()
    photoFiles.deleteQuietly(raw)
    return target.absolutePath
}
