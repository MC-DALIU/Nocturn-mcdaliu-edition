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

/** Linux stores the session with the local AES-GCM implementation. */
internal fun createSessionStore(file: Path): SessionStore = LinuxSessionStore(file)
