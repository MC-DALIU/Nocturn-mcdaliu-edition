package dev.nocturn.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopScaleTest {
    @Test
    fun xftDpiConvertsToALogicalScale() {
        assertEquals(1.5f, xftDpiScale("Xft.dpi:\t144\n"))
        assertEquals(1.25f, xftDpiScale("Xft.dpi: 120"))
        assertEquals(1f, xftDpiScale("Xft.dpi:\t96"))
        assertNull(xftDpiScale("Xcursor.size: 32"))
        assertNull(xftDpiScale("Xft.dpi: not-a-number"))
    }

    @Test
    fun explicitEnvironmentScaleWinsOverXftDpi() {
        assertEquals(
            1.75f,
            detectDesktopUiScale(
                osName = "Linux",
                env = mapOf("NOCTURN_UI_SCALE" to "1.75"),
                xrdbQuery = { "Xft.dpi: 144" },
            ),
        )
        assertEquals(
            1.5f,
            detectDesktopUiScale(
                osName = "Linux",
                env = emptyMap(),
                xrdbQuery = { "Xft.dpi: 144" },
            ),
        )
        assertEquals(
            2f,
            detectDesktopUiScale(osName = "Linux", env = mapOf("GDK_SCALE" to "2"), xrdbQuery = { null }),
        )
        assertEquals(
            1f,
            detectDesktopUiScale(
                osName = "Linux",
                env = mapOf("NOCTURN_UI_SCALE" to "1"),
                xrdbQuery = { "Xft.dpi: 144" },
            ),
        )
        assertEquals(1f, detectDesktopUiScale(osName = "Windows 11", env = emptyMap(), xrdbQuery = { "Xft.dpi: 144" }))
    }
}
