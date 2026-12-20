package dev.nocturn.desktop

import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Parses the Xft.dpi resource that KDE/GNOME set for XWayland applications. */
internal fun xftDpiScale(output: String): Float? {
    val match = Regex("""(?m)^\s*Xft\.dpi:\s*([0-9]+(?:\.[0-9]+)?)""").find(output) ?: return null
    val dpi = match.groupValues[1].toFloatOrNull() ?: return null
    if (!dpi.isFinite() || dpi < 72f) return null
    return ((dpi / 96f) * 100f).roundToInt() / 100f
}

internal fun parseUiScale(raw: String?): Float? =
    raw?.trim()?.toFloatOrNull()?.takeIf { it.isFinite() && it in 1f..4f }

internal fun detectDesktopUiScale(
    osName: String = System.getProperty("os.name").orEmpty(),
    env: Map<String, String> = System.getenv(),
    xrdbQuery: () -> String? = ::queryXftDpi,
): Float {
    if (isWindowsPlatform(osName)) return 1f
    parseUiScale(env["NOCTURN_UI_SCALE"])?.let { return it }
    parseUiScale(env["GDK_SCALE"])?.takeIf { it > 1f }?.let { return it }
    xrdbQuery()?.let(::xftDpiScale)?.let { return it.coerceIn(1f, 4f) }
    return 1f
}

private fun queryXftDpi(): String? = runCatching {
    val process = ProcessBuilder("xrdb", "-query").redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    if (!process.waitFor(1, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return@runCatching null
    }
    output
}.getOrNull()
