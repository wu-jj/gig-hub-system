package com.scxd.gig.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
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

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C7FF),
    onPrimary = Color(0xFF002E69),
    primaryContainer = Color(0xFF00458F),
    onPrimaryContainer = Color(0xFFE9F1FC),
    secondary = Color(0xFF9DD49F),
    onSecondary = Color(0xFF00390F),
    secondaryContainer = Color(0xFF15521B),
    onSecondaryContainer = Color(0xFFDFF5E6),
    tertiary = Color(0xFFF5BF6B),
    onTertiary = Color(0xFF442B00),
    tertiaryContainer = Color(0xFF624000),
    onTertiaryContainer = Color(0xFFFCF1DA),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFFEE7E4),
    background = Color(0xFF121316),
    onBackground = Color(0xFFE3E2E6),
    surface = Color(0xFF17263B),
    onSurface = Color(0xFFE3E2E6),
    surfaceVariant = Color(0xFF50637A),
    onSurfaceVariant = Color(0xFFDCE5F0),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF50637A)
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

@Composable
fun GigHubTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = GigTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp)
        ),
        content = content
    )
}
