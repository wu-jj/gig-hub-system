package com.scxd.gig.app.core.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * 照片文件管理。
 *
 * 全部落在应用私有目录，不写公共存储：现场照片属于业务凭证，
 * 账号切换或退出时也便于按归属清理，不留到系统相册。
 */
class PhotoFiles(private val context: Context) {

    private val root: File
        get() = File(context.filesDir, "photos").apply { if (!exists()) mkdirs() }

    /** 新建一个空文件用于相机输出。 */
    fun newCaptureFile(prefix: String = "capture"): File {
        val name = "${prefix}_${System.currentTimeMillis()}_${(0..9999).random()}.jpg"
        return File(root, name)
    }

    /** 把位图按 JPEG 写出，返回落盘文件。 */
    fun save(bitmap: Bitmap, file: File, quality: Int = 88): File {
        if (!file.parentFile!!.exists()) file.parentFile!!.mkdirs()
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
        return file
    }

    /** 交给系统相机或图片查看器用的内容 URI。 */
    fun uriFor(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun exists(path: String?): Boolean = !path.isNullOrBlank() && File(path).exists()

    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    /** 按文件名删除，用于补传成功后释放本地副本。 */
    fun deleteQuietly(file: File?) {
        runCatching { file?.delete() }
    }
}
