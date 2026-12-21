package dev.nocturn.desktop

/** User-visible product name. Executable names, data directories and D-Bus IDs stay on [APP_ID]. */
internal const val APP_DISPLAY_NAME = "Nocturn MC-DALIU Edition"
internal const val APP_ID = "Nocturn"
internal const val APP_VERSION_FALLBACK = "0.2.0"
internal const val APP_REPOSITORY_URL = "https://github.com/MC-DALIU/Nocturn-mcdaliu-edition"
internal const val APP_UPSTREAM_URL = "https://github.com/XSong1205/Nocturn"

internal fun appVersion(): String =
    System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() } ?: APP_VERSION_FALLBACK
