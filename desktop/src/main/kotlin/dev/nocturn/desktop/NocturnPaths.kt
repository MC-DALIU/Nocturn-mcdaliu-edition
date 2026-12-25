package dev.nocturn.desktop

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

internal fun nodeBinaryName(): String = "node"

/**
 * jpackage image root for the running app. Linux puts the launcher in `<image>/bin/Nocturn`.
 */
internal fun jpackageImageDir(
    appPath: String? = System.getProperty("jpackage.app-path"),
): Path? {
    if (appPath.isNullOrBlank()) return null
    val launcher = Path.of(appPath).toAbsolutePath().parent ?: return null
    return launcher.parent
}

/** Per-user data root: `$XDG_DATA_HOME/nocturn`, defaulting to `~/.local/share/nocturn`. */
internal fun nocturnDataRoot(
    env: Map<String, String> = System.getenv(),
    userHome: String = System.getProperty("user.home").orEmpty(),
): Path {
    val base = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }
        ?: Path.of(userHome, ".local", "share").toString()
    return Path.of(base, "nocturn")
}

internal fun desktopDataFolder(): String =
    System.getenv("NOCTURN_LIBRARY_DIR")
        ?: System.getProperty("nocturn.dataDir")
        ?: nocturnDataRoot().toString()

internal fun isXfceDesktop(
    env: Map<String, String> = System.getenv(),
): Boolean = listOf("XDG_CURRENT_DESKTOP", "DESKTOP_SESSION", "XDG_SESSION_DESKTOP")
    .any { key -> env[key]?.lowercase()?.contains("xfce") == true }

/** XFCE often runs on VMs without a usable GLX context; software is the safe default there. */
internal fun defaultRenderMode(
    env: Map<String, String> = System.getenv(),
    hasOpenGL: Boolean? = null,
): String = when {
    isXfceDesktop(env) -> RENDER_MODE_SOFTWARE
    hasOpenGL == false -> RENDER_MODE_SOFTWARE
    hasOpenGL == true -> RENDER_MODE_OPENGL
    detectOpenGLSupport() -> RENDER_MODE_OPENGL
    else -> RENDER_MODE_SOFTWARE
}

private fun hasDriDevice(): Boolean = File("/dev/dri").listFiles()
    ?.any { it.name.startsWith("card") || it.name.startsWith("renderD") } == true

private fun queryGlxInfo(): String? = runCatching {
    val process = ProcessBuilder("glxinfo", "-B").redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    if (!process.waitFor(2, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return@runCatching null
    }
    output
}.getOrNull()

/** Prefer glxinfo when present; otherwise use the DRM device as a conservative fallback. */
internal fun detectOpenGLSupport(
    glxInfo: () -> String? = ::queryGlxInfo,
    driDevice: () -> Boolean = ::hasDriDevice,
): Boolean {
    val output = glxInfo()
    if (output != null) {
        if (!output.contains("OpenGL version string", ignoreCase = true)) return false
        if (output.contains("unable to open display", ignoreCase = true)) return false
        return !output.contains("Error:", ignoreCase = true)
    }
    return driDevice()
}

internal data class WindowDimensions(
    val width: Int,
    val height: Int,
    val minWidth: Int,
    val minHeight: Int,
)

/** Keeps the initial frame and its minimum size inside the usable X11 screen area. */
internal fun initialWindowDimensions(
    screenWidth: Int,
    screenHeight: Int,
    uiScale: Float,
): WindowDimensions {
    val scale = uiScale.coerceIn(1f, 4f)
    val availableWidth = (screenWidth - 32).coerceAtLeast(420)
    val availableHeight = (screenHeight - 96).coerceAtLeast(360)
    val width = (minOf(screenWidth / scale - 32f, 1240f).coerceAtLeast(420f) * scale)
        .roundToInt().coerceAtMost(availableWidth)
    val height = (minOf(screenHeight / scale - 32f, 780f).coerceAtLeast(360f) * scale)
        .roundToInt().coerceAtMost(availableHeight)
    return WindowDimensions(
        width = width,
        height = height,
        minWidth = minOf((420f * scale).roundToInt(), width).coerceAtLeast(360),
        minHeight = minOf((360f * scale).roundToInt(), height).coerceAtLeast(320),
    )
}

internal fun isSoftwareRendering(
    env: Map<String, String> = System.getenv(),
    property: String? = System.getProperty("skiko.renderApi"),
): Boolean {
    val override = env["SKIKO_RENDER_API"]?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
    val mode = override ?: property?.trim()?.uppercase()
    return mode?.startsWith("SOFTWARE") == true
}

internal fun writableDataDir(primary: Path, fallback: Path): Path {
    for (dir in listOf(primary, fallback)) {
        try {
            Files.createDirectories(dir)
            Files.delete(Files.createTempFile(dir, ".probe-", ".tmp"))
            return dir
        } catch (_: IOException) {
            // Try the portable-data fallback before giving up.
        }
    }
    throw IOException("No writable Nocturn data directory")
}
