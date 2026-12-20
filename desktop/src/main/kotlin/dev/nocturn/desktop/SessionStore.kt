package dev.nocturn.desktop

import java.nio.file.Path

/**
 * Encrypted-at-rest storage for the saved Music session.
 *
 * [read] returns `null` only when no session has been saved. Unreadable, corrupt or
 * undecryptable data throws instead of being reported as a missing session, so a transient
 * failure never silently discards the saved login.
 */
internal interface SessionStore {
    fun save(value: String)
    fun read(): String?
    fun clear()
}

/** Windows keeps the existing DPAPI store; POSIX platforms use the local AES-GCM store. */
internal fun createSessionStore(file: Path): SessionStore =
    if (isWindowsPlatform()) {
        WindowsSessionStore(file)
    } else {
        LinuxSessionStore(file)
    }
