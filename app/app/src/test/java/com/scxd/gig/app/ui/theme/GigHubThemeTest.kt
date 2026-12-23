package com.scxd.gig.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.scxd.gig.app.ui.common.WorkshopNavy
import org.junit.Assert.assertEquals
import org.junit.Test

/** 按车间工单原型校验页面、卡片与深蓝页头的颜色。 */
class GigHubThemeTest {

    @Test
    fun workshopUsesLightSurfacesAndNavyHeader() {
        assertEquals(Color(0xFFF2F5F9), WorkshopColors.background)
        assertEquals(Color.White, WorkshopColors.surface)
        assertEquals(Color(0xFF17263B), WorkshopColors.onBackground)
        assertEquals(Color(0xFF17263B), WorkshopColors.onSurface)
        assertEquals(Color(0xFF153251), WorkshopNavy)
    }
}
