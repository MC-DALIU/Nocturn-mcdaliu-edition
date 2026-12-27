package dev.nocturn.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import com.materialkolor.score.Score
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.image.BufferedImage
import java.net.HttpURLConnection
import java.net.URL
import javax.imageio.ImageIO
import kotlin.math.ceil

/**
 * Extract a Monet seed from the cover and use its hue/chroma to paint the player surface.
 * The cover itself stays the foreground artwork; this is a color surface, not a blurred copy.
 */
internal fun extractDominantSeedColor(image: BufferedImage): Color? {
    val step = ceil(maxOf(image.width, image.height) / 64.0).toInt().coerceAtLeast(1)
    val populations = linkedMapOf<Int, Int>()
    var y = 0
    while (y < image.height) {
        var x = 0
        while (x < image.width) {
            val argb = image.getRGB(x, y)
            if (((argb ushr 24) and 0xFF) >= 128) {
                val opaque = argb or (0xFF shl 24)
                populations[opaque] = (populations[opaque] ?: 0) + 1
            }
            x += step
        }
        y += step
    }
    if (populations.isEmpty()) return null
    val dominant = populations.maxByOrNull { it.value }?.key ?: return null
    val reduced = populations.entries.sortedByDescending { it.value }.take(64)
        .associate { it.key to it.value }
    val seed = runCatching {
        Score.score(reduced, desired = 1, fallbackColorArgb = dominant).firstOrNull()
    }.getOrNull() ?: dominant
    return Color(seed)
}

internal fun derivePlayerBackgroundColor(seed: Color, dark: Boolean): Color {
    val source = Hct.fromInt(seed.toArgb())
    val tone = if (dark) 10.0 else 94.0
    if (source.chroma < 5.0) return Color(Hct.from(source.hue, 0.0, tone).toInt())
    val chroma = (source.chroma * 0.55 + 8.0).coerceAtMost(48.0)
    return Color(Hct.from(source.hue, chroma, tone).toInt())
}

private suspend fun fetchCoverSeedColor(cover: String): Color? = withContext(Dispatchers.IO) {
    try {
        val connection = URL(cover).openConnection() as HttpURLConnection
        connection.connectTimeout = 4_000
        connection.readTimeout = 6_000
        connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        connection.inputStream.use { ImageIO.read(it) }?.let(::extractDominantSeedColor)
    } catch (_: Exception) {
        null
    }
}

@Composable
internal fun rememberPlayerArtworkSeed(cover: String?, fallback: Color): State<Color> {
    val seed = remember(cover, fallback) { mutableStateOf(fallback) }
    LaunchedEffect(cover, fallback) {
        if (cover.isNullOrBlank()) {
            seed.value = fallback
            return@LaunchedEffect
        }
        seed.value = fetchCoverSeedColor(cover) ?: fallback
    }
    return seed
}

@Composable
internal fun PlayerMonetBackdrop(seed: Color, dark: Boolean, modifier: Modifier = Modifier) {
    val target = remember(seed, dark) { derivePlayerBackgroundColor(seed, dark) }
    val background by animateColorAsState(target, tween(600), label = "player-monet-surface")
    Box(modifier.fillMaxSize().background(background))
}
