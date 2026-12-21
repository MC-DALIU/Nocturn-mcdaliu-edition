package dev.nocturn.desktop

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The UI volume is a perceptual 0..100 control, while JavaFX/ALSA take a linear amplitude.
 * Map 0..1 to a 36 dB logarithmic range so each wheel notch changes loudness evenly:
 * 0 is silent, 0.5 is about -18 dB, and 1.0 is full scale.
 */
internal fun perceptualVolume(volume: Float): Float {
    val value = volume.coerceIn(0f, 1f)
    if (value <= 0f) return 0f
    return 10.0.pow(-36.0 * (1.0 - value) / 20.0).toFloat().coerceIn(0f, 1f)
}

internal fun volumePercent(volume: Float, muted: Boolean): Int =
    if (muted) 0 else (volume.coerceIn(0f, 1f) * 100f).roundToInt()
