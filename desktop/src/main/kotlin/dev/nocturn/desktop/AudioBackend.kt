package dev.nocturn.desktop

import java.io.File
import java.net.URI
import java.nio.file.Path

internal interface AudioBackend : AutoCloseable {
    fun play(
        uri: URI,
        volume: Float,
        onUpdate: (AudioProgress) -> Unit,
        onEnd: () -> Unit,
        onError: () -> Unit,
        temporaryFile: Path? = null,
        speed: Float = 1f,
    )

    fun pause()
    fun resume()
    fun seek(positionMs: Long)
    fun setSpeed(speed: Float)
    fun setVolume(volume: Float)
    fun stop()
}

/**
 * Chooses mpv when available and keeps JavaFX Media as the fallback.
 * NOCTURN_AUDIO_BACKEND=javafx forces the old backend for troubleshooting.
 */
internal class DesktopAudio {
    private val backend: AudioBackend = createBackend()

    fun play(
        uri: URI,
        volume: Float,
        onUpdate: (AudioProgress) -> Unit,
        onEnd: () -> Unit,
        onError: () -> Unit,
        temporaryFile: Path? = null,
        speed: Float = 1f,
    ) = backend.play(uri, volume, onUpdate, onEnd, onError, temporaryFile, speed)

    fun pause() = backend.pause()
    fun resume() = backend.resume()
    fun seek(positionMs: Long) = backend.seek(positionMs)
    fun setSpeed(speed: Float) = backend.setSpeed(speed)
    fun setVolume(volume: Float) = backend.setVolume(volume)
    fun stop() = backend.stop()
    fun close() = backend.close()

    private fun createBackend(): AudioBackend {
        val requested = System.getenv("NOCTURN_AUDIO_BACKEND")?.trim()?.lowercase()
        if (requested == "javafx") return JavaFxAudio()
        if (requested == "mpv" || requested == null) {
            if (hasExecutable("mpv")) return MpvAudio()
        }
        return JavaFxAudio()
    }

    private fun hasExecutable(name: String): Boolean {
        val path = System.getenv("PATH").orEmpty()
        return path.split(File.pathSeparator).any { directory ->
            File(directory, name).let { it.isFile && it.canExecute() }
        }
    }
}
