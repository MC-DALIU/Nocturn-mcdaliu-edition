package dev.nocturn.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.math.pow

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

    @Test
    fun volumeUsesAUniformDecibelCurveAndReportsPercent() {
        assertEquals(0f, perceptualVolume(0f), 0.0001f)
        assertEquals(1f, perceptualVolume(1f), 0.0001f)
        assertEquals(10.0.pow(-18.0 / 20.0).toFloat(), perceptualVolume(0.5f), 0.0001f)
        assertEquals(10.0.pow(-27.0 / 20.0).toFloat(), perceptualVolume(0.25f), 0.0001f)
        assertEquals(65, volumePercent(0.65f, muted = false))
        assertEquals(0, volumePercent(0.65f, muted = true))
    }
}
