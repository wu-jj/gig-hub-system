package com.scxd.gig.app.ui.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.scxd.gig.app.core.util.PhotoFiles
import com.scxd.gig.app.core.util.Watermark
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 拍照方向回归测试。
 *
 * 使用宽高不同、四角颜色不同的照片，避免镜像与旋转方向颠倒时仅凭尺寸误判。
 */
@RunWith(AndroidJUnit4::class)
class PhotoOrientationTest {

    /** 模拟相机横向存储、竖向查看的照片，校验上传用 JPEG 的像素方向和底部水印。 */
    @Test
    fun savedPortraitHasBottomWatermarkAndNoSecondRotation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val files = PhotoFiles(context)
        val raw = File.createTempFile("camera-raw-", ".jpg", context.cacheDir)
        val result = File.createTempFile("camera-marked-", ".jpg", context.cacheDir)
        try {
            val sample = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888)
            try {
                sample.eraseColor(Color.WHITE)
                files.save(sample, raw)
            } finally {
                sample.recycle()
            }
            ExifInterface(raw.absolutePath).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val upright = decodeOrientedPhoto(raw)
            try {
                val marked = Watermark.apply(upright, listOf("到岗照", "机台 A-07", "时间 08:00"))
                try {
                    files.save(marked, result)
                } finally {
                    if (marked !== upright) marked.recycle()
                }
            } finally {
                upright.recycle()
            }

            val saved = checkNotNull(BitmapFactory.decodeFile(result.absolutePath))
            try {
                assertEquals(320, saved.width)
                assertEquals(480, saved.height)
                // 水印底色横跨照片底部，右侧远离文字，便于稳定取样。
                assertTrue(Color.red(saved.getPixel(304, 16)) > 235)
                assertTrue(Color.red(saved.getPixel(304, 464)) < 160)
            } finally {
                saved.recycle()
            }
            val direction = ExifInterface(result.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            // 部分系统对未写入方向的 JPEG 返回未定义值，两种情况都不要求再次旋转。
            assertTrue(
                direction == ExifInterface.ORIENTATION_NORMAL ||
                    direction == ExifInterface.ORIENTATION_UNDEFINED
            )
        } finally {
            raw.delete()
            result.delete()
        }
    }

    /** 期望值按左上、右上、左下、右下的顺序，标出校正后各角对应的原图位置。 */
    @Test
    fun correctsAllExifOrientationsBeforeWatermark() {
        val cases = mapOf(
            null to "ABCD",
            ExifInterface.ORIENTATION_UNDEFINED to "ABCD",
            ExifInterface.ORIENTATION_NORMAL to "ABCD",
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL to "BADC",
            ExifInterface.ORIENTATION_ROTATE_180 to "DCBA",
            ExifInterface.ORIENTATION_FLIP_VERTICAL to "CDAB",
            ExifInterface.ORIENTATION_TRANSPOSE to "ACBD",
            ExifInterface.ORIENTATION_ROTATE_90 to "CADB",
            ExifInterface.ORIENTATION_TRANSVERSE to "DBCA",
            ExifInterface.ORIENTATION_ROTATE_270 to "BDAC"
        )
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("photo-orientation-", ".jpg", cache)
        try {
            writeSample(file)
            for ((orientation, expected) in cases) {
                if (orientation != null) {
                    ExifInterface(file.absolutePath).apply {
                        setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                        saveAttributes()
                    }
                }
                val photo = decodeOrientedPhoto(file)
                try {
                    val swapped = orientation != null && orientation in 5..8
                    val message = "照片方向 $orientation"
                    assertEquals(message, if (swapped) 32 else 48, photo.width)
                    assertEquals(message, if (swapped) 48 else 32, photo.height)
                    assertEquals(message, expected, cornerLabels(photo))
                } finally {
                    photo.recycle()
                }
            }
        } finally {
            file.delete()
        }
    }

    /** 将照片分为四个色块，取样时避开交界处。 */
    private fun writeSample(file: File) {
        val sample = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
        try {
            val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)
            for (y in 0 until sample.height) {
                for (x in 0 until sample.width) {
                    sample.setPixel(x, y, colors[y / 16 * 2 + x / 24])
                }
            }
            file.outputStream().use { assertTrue(sample.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        } finally {
            sample.recycle()
        }
    }

    /** 按主色通道识别标记，容许 JPEG 压缩造成的轻微色差。 */
    private fun cornerLabels(photo: Bitmap): String = buildString {
        for (y in listOf(6, photo.height - 7)) {
            for (x in listOf(6, photo.width - 7)) {
                val pixel = photo.getPixel(x, y)
                val red = Color.red(pixel) > 160
                val green = Color.green(pixel) > 160
                val blue = Color.blue(pixel) > 160
                append(
                    when {
                        red && green && blue -> 'D'
                        red && !green && !blue -> 'A'
                        !red && green && !blue -> 'B'
                        !red && !green && blue -> 'C'
                        else -> '?'
                    }
                )
            }
        }
    }
}
