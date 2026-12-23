package com.scxd.gig.app.ui.theme

import android.content.res.Configuration
import android.os.Build
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.scxd.gig.app.R
import com.scxd.gig.app.ui.common.WorkshopNavy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 仅切换测试上下文的夜间配置，避免影响真机系统设置和当前账号。 */
@RunWith(AndroidJUnit4::class)
class WindowThemeTest {

    @Test
    fun windowMatchesWorkshopColorsInBothSystemModes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (mode in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            val configured = context.createConfigurationContext(Configuration().apply { uiMode = mode })
            val theme = ContextThemeWrapper(configured, R.style.Theme_GigHub).theme
            fun attribute(id: Int): Int {
                val value = TypedValue()
                assertTrue(theme.resolveAttribute(id, value, true))
                return value.data
            }

            assertEquals(WorkshopColors.background.toArgb(), attribute(android.R.attr.windowBackground))
            assertEquals(WorkshopNavy.toArgb(), attribute(android.R.attr.statusBarColor))
            assertEquals(0, attribute(android.R.attr.windowLightStatusBar))
            assertEquals(WorkshopColors.surface.toArgb(), attribute(android.R.attr.navigationBarColor))
            if (Build.VERSION.SDK_INT >= 27) {
                assertTrue(attribute(android.R.attr.windowLightNavigationBar) != 0)
            }
            if (Build.VERSION.SDK_INT >= 29) {
                assertEquals(0, attribute(android.R.attr.forceDarkAllowed))
            }
            if (Build.VERSION.SDK_INT >= 31) {
                assertEquals(WorkshopColors.background.toArgb(), attribute(android.R.attr.windowSplashScreenBackground))
            }
        }
    }
}
