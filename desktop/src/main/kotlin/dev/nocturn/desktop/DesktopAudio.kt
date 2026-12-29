package dev.nocturn.desktop

import javafx.application.Platform
import javafx.beans.value.ChangeListener
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import java.net.URI
import java.nio.file.Path
import javax.swing.SwingUtilities
import javax.swing.Timer

internal data class AudioProgress(
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    val sampledAtNanos: Long = System.nanoTime(),
    val discontinuity: Long = 0L,
    val speed: Float = 1f,
)

/** The desktop window owns this bridge. Commands and callbacks run on the Swing EDT. */
internal class JavaFxAudio : AudioBackend {
    private var initialized = false
    private var ownsRuntime = false
    private var closed = false

    @Volatile
    private var current: Track? = null

    override fun play(
        uri: URI,
        volume: Float,
        onUpdate: (AudioProgress) -> Unit,
        onEnd: () -> Unit,
        onError: () -> Unit,
        temporaryFile: Path?,
        speed: Float,
    ) {
        if (closed) return
        stop()
        val track = Track(onUpdate, onEnd, onError, temporaryFile)
        current = track
        track.timeout.start()
        // JavaFX starts lazily so the library and search still work without a media device.
        try {
            require(uri.scheme == "file" || uri.scheme == "https")
            if (!initialized) {
                try {
                    Platform.startup { Platform.setImplicitExit(false) }
                    ownsRuntime = true
                } catch (_: IllegalStateException) {
                    // A different JavaFX component already started the toolkit.
                }
                initialized = true
            }
            track.runOnFx { open(uri, volume, speed) }
        } catch (_: Exception) {
            track.finish(success = false)
        } catch (_: LinkageError) {
            track.finish(success = false)
        }
    }

    override fun pause() {
        current?.runOnFx { player?.pause() }
    }

    override fun resume() {
        current?.let { track ->
            track.timeout.restart()
            track.runOnFx { player?.play() }
        }
    }

    override fun seek(positionMs: Long) {
        current?.runOnFx {
            val active = player ?: return@runOnFx
            val duration = active.totalDuration.millisOrZero()
            val target = positionMs.coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
            seekRevision++
            active.seek(Duration.millis(target.toDouble()))
        }
    }

    override fun setSpeed(speed: Float) {
        current?.runOnFx { changeSpeed(speed) }
    }

    override fun setVolume(volume: Float) {
        current?.runOnFx { player?.volume = perceptualVolume(volume).toDouble() }
    }

    override fun stop() {
        val track = current ?: return
        current = null
        track.timeout.stop()
        if (initialized) Platform.runLater { track.release() }
    }

    override fun close() {
        if (closed) return
        closed = true
        stop()
        if (ownsRuntime) Platform.runLater { Platform.exit() }
    }

    // Both queues check the same track identity. Already posted progress or end events cannot
    // update the UI, release the new player or advance the queue after a track switch.
    private inner class Track(
        private val onUpdate: (AudioProgress) -> Unit,
        private val onEnd: () -> Unit,
        private val onError: () -> Unit,
        private val temporaryFile: Path?,
    ) {
        var seekRevision = 0L

        // Run the watchdog on the EDT so a stalled native media call cannot suppress the error.
        val timeout = Timer(15_000) {
            if (current === this) {
                stop()
                onError()
            }
        }.apply { isRepeats = false }

        // Everything touching MediaPlayer runs on the JavaFX application thread.
        var player: MediaPlayer? = null
            private set
        private var media: Media? = null
        private var timeListener: ChangeListener<Duration>? = null
        private var released = false
        @Volatile
        private var completed = false

        fun runOnFx(action: Track.() -> Unit) {
            Platform.runLater {
                if (current !== this) return@runLater
                try {
                    action()
                } catch (_: Exception) {
                    finish(success = false)
                } catch (_: LinkageError) {
                    finish(success = false)
                }
            }
        }

        fun open(uri: URI, volume: Float, speed: Float) {
            val media = Media(uri.toASCIIString())
            this.media = media
            val active = MediaPlayer(media)
            player = active
            active.rate = speed.toDouble()
            active.volume = perceptualVolume(volume).toDouble()
            val failed = Runnable { if (player === active) finish(success = false) }
            media.onError = failed
            active.onError = failed
            active.onHalted = failed
            active.setOnEndOfMedia { if (player === active) finish(success = true) }
            active.setOnPlaying { report() }
            active.setOnPaused { report() }
            active.setOnStalled { report() }
            val listener = ChangeListener<Duration> { _, _, _ -> report() }
            timeListener = listener
            active.currentTimeProperty().addListener(listener)
            if (active.error != null || media.error != null) failed.run() else active.play()
        }

        fun changeSpeed(speed: Float) {
            player?.rate = speed.toDouble()
            report()
        }

        private fun report() {
            if (current !== this) return
            val active = player ?: return
            val status = active.status
            val progress = AudioProgress(
                active.currentTime.millisOrZero(),
                active.totalDuration.millisOrZero(),
                status == MediaPlayer.Status.PLAYING,
                discontinuity = seekRevision,
                speed = active.rate.toFloat(),
            )
            SwingUtilities.invokeLater {
                if (current !== this) return@invokeLater
                when (status) {
                    MediaPlayer.Status.PAUSED -> timeout.stop()
                    MediaPlayer.Status.PLAYING -> timeout.restart()
                    else -> Unit
                }
                onUpdate(progress)
            }
        }

        fun release() {
            if (released) return
            released = true
            val active = player
            player = null
            timeListener?.let { active?.currentTimeProperty()?.removeListener(it) }
            timeListener = null
            active?.setOnEndOfMedia(null)
            active?.onError = null
            active?.onHalted = null
            media?.onError = null
            media = null
            active?.stop()
            active?.dispose()
            temporaryFile?.toFile()?.let { if (!it.delete() && it.exists()) it.deleteOnExit() }
        }

        fun finish(success: Boolean) {
            if (completed) return
            completed = true
            release()
            SwingUtilities.invokeLater {
                if (current !== this) return@invokeLater
                current = null
                timeout.stop()
                if (success) onEnd() else onError()
            }
        }
    }
}

private fun Duration.millisOrZero(): Long =
    if (isUnknown || isIndefinite) 0L else toMillis().toLong().coerceAtLeast(0L)
