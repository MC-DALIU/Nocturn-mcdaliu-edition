package dev.nocturn.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopVolumeStepTest {
    @Test
    fun oneWheelNotchChangesVolumeByOnePercent() {
        assertEquals(0.66f, steppedVolume(0.65f, 1), 0.0001f)
        assertEquals(0.64f, steppedVolume(0.65f, -1), 0.0001f)
        assertEquals(0.01f, steppedVolume(0f, 1), 0.0001f)
        assertEquals(0f, steppedVolume(0f, -1), 0.0001f)
        assertEquals(1f, steppedVolume(1f, 1), 0.0001f)
        assertEquals(0.99f, steppedVolume(1f, -1), 0.0001f)
    }
}
