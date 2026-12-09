package com.scxd.gig.app.core.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.max

/**
 * 照片水印。
 *
 * 需求 FE-09 / FE-22 要求工位照与到岗照必须含时间与机台号水印；
 * 水印在端侧先烧进像素，后端另行记录 shotAt 与 machineCode 字段，两者互为校验。
 */
object Watermark {

    /**
     * 在原图左下角叠加半透明底与若干行文字。
     * 返回新位图，不修改入参；调用方负责回收原图。
     */
    fun apply(source: Bitmap, lines: List<String>): Bitmap {
        val text = lines.filter { it.isNotBlank() }
        if (text.isEmpty()) return source

        val width = source.width
        val height = source.height
        // 字号随照片宽度自适应，保证小图也看得清、大图不遮挡主体。
        val fontSize = max(18f, width / 26f)
        val padding = (fontSize * 0.6f).toInt()
        val lineHeight = (fontSize * 1.35f).toInt()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = fontSize
            isFakeBoldText = true
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, 0, 0, 0)
        }

        val boxHeight = lineHeight * text.size + padding * 2
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(source, 0f, 0f, null)
        canvas.drawRect(Rect(0, height - boxHeight, width, height), bgPaint)

        var baseline = height - boxHeight + padding + fontSize
        text.forEach { line ->
            canvas.drawText(line, padding.toFloat(), baseline, paint)
            baseline += lineHeight
        }
        return result
    }
}
