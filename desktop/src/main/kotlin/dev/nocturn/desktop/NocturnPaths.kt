package dev.nocturn.desktop

import java.nio.file.Path

internal fun isWindowsPlatform(osName: String = System.getProperty("os.name").orEmpty()): Boolean =
    osName.startsWith("Windows", ignoreCase = true)

internal fun nodeBinaryName(osName: String = System.getProperty("os.name").orEmpty()): String =
    if (isWindowsPlatform(osName)) "node.exe" else "node"

/**
 * jpackage image root for the running app: Windows keeps `<image>/Nocturn.exe` at the root,
 * while Linux puts the launcher in `<image>/bin/Nocturn`.
 */
internal fun jpackageImageDir(
    appPath: String? = System.getProperty("jpackage.app-path"),
    osName: String = System.getProperty("os.name").orEmpty(),
): Path? {
    if (appPath.isNullOrBlank()) return null
    val launcher = Path.of(appPath).toAbsolutePath().parent ?: return null
    return if (isWindowsPlatform(osName)) launcher else launcher.parent
}

/** Per-user data root: %LOCALAPPDATA%\Nocturn on Windows, $XDG_DATA_HOME/nocturn elsewhere. */
internal fun nocturnDataRoot(
    osName: String = System.getProperty("os.name").orEmpty(),
    env: Map<String, String> = System.getenv(),
    userHome: String = System.getProperty("user.home").orEmpty(),
): Path = if (isWindowsPlatform(osName)) {
    Path.of(env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() } ?: userHome, "Nocturn")
} else {
    val base = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }
        ?: Path.of(userHome, ".local", "share").toString()
    Path.of(base, "nocturn")
}
