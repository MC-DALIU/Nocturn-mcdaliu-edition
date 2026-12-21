package dev.nocturn.desktop

/**
 * AWT, JavaFX and Coil keep native and pooled threads that occasionally keep the JVM alive
 * after the Compose window has already been disposed. Give normal cleanup a short grace period,
 * then terminate the process even if one of those external shutdown paths is stuck.
 */
private const val EXIT_GRACE_MILLIS = 5_000L

internal fun installShutdownWatchdog() {
    Runtime.getRuntime().addShutdownHook(
        Thread({
            val watchdog = Thread({
                try {
                    Thread.sleep(EXIT_GRACE_MILLIS)
                    Runtime.getRuntime().halt(0)
                } catch (_: InterruptedException) {
                    // The JVM is already shutting down; a normal halt will follow.
                }
            }, "nocturn-shutdown-watchdog")
            watchdog.isDaemon = true
            watchdog.start()
        }, "nocturn-shutdown-hook"),
    )
}

internal fun scheduleForcedExit() {
    Thread({
        try {
            Thread.sleep(EXIT_GRACE_MILLIS)
            Runtime.getRuntime().halt(0)
        } catch (_: InterruptedException) {
            // Normal exit won the race.
        }
    }, "nocturn-exit-watchdog").apply {
        isDaemon = true
        start()
    }
}
