package com.scxd.gig.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val WorkshopColors = lightColorScheme(
    primary = Color(0xFF145DCA),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9F1FC),
    onPrimaryContainer = Color(0xFF145DCA),
    secondary = Color(0xFF146C35),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFF5E6),
    onSecondaryContainer = Color(0xFF146C35),
    tertiary = Color(0xFF8A5200),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCF1DA),
    onTertiaryContainer = Color(0xFF8A5200),
    error = Color(0xFFA62A1E),
    onError = Color.White,
    errorContainer = Color(0xFFFEE7E4),
    onErrorContainer = Color(0xFFA62A1E),
    background = Color(0xFFF2F5F9),
    onBackground = Color(0xFF17263B),
    surface = Color.White,
    onSurface = Color(0xFF17263B),
    surfaceVariant = Color(0xFFEEF3FA),
    onSurfaceVariant = Color(0xFF50637A),
    outline = Color(0xFFAABDD5),
    outlineVariant = Color(0xFFDCE5F0)
)

/**
 * 车间现场多为强光环境，字号整体偏大一号，状态与时间等关键信息不靠缩放区分。
 */
private val GigTypography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    titleSmall = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
)

/** 车间原型固定使用浅色，设备定时切换夜间模式时也保留同一套背景与文字颜色。 */
@Composable
fun GigHubTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WorkshopColors,
        typography = GigTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp)
        ),
        content = content
    )
}
