package dev.nocturn.desktop

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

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
