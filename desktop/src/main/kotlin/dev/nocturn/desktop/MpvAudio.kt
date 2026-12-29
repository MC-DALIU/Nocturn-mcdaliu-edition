package dev.nocturn.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.StandardProtocolFamily
import java.net.URI
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.roundToLong

/**
 * mpv IPC audio backend. One long-lived mpv process receives loadfile/seek/property
 * commands over a private Unix socket; no video or JavaFX Media pipeline is involved.
 */
internal class MpvAudio : AudioBackend {
    private val processLock = Any()
    private val writeLock = Any()
    @Volatile
    private var current: MpvTrack? = null
    @Volatile
    private var closed = false
    private var process: Process? = null
    private var channel: SocketChannel? = null
    private var output: OutputStream? = null
    private var reader: Thread? = null
    private var socketDirectory: Path? = null
    private var defaultVolume = 0.65f
    private var defaultSpeed = 1f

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
        val track = MpvTrack(onUpdate, onEnd, onError, temporaryFile, volume, speed)
        current = track
        track.timeout.start()
        if (!ensureProcess()) {
            track.finish(false)
            return
        }
        track.speed = speed
        track.volume = volume
        if (!send("loadfile", mpvTarget(uri), "replace") ||
            !send("set_property", "pause", false) ||
            !send("set_property", "speed", speed.toDouble()) ||
            !send("set_property", "volume", volume.coerceIn(0f, 1f) * 100.0)
        ) {
            track.finish(false)
        }
    }

    override fun pause() {
        current?.let { track ->
            track.timeout.stop()
            send("set_property", "pause", true)
        }
    }

    override fun resume() {
        current?.let { track ->
            track.timeout.restart()
            send("set_property", "pause", false)
        }
    }

    override fun seek(positionMs: Long) {
        val track = current ?: return
        track.seekRevision++
        send("seek", positionMs.coerceAtLeast(0L) / 1000.0, "absolute")
    }

    override fun setSpeed(speed: Float) {
        defaultSpeed = speed
        current?.let {
            it.speed = speed
            send("set_property", "speed", speed.toDouble())
        }
    }

    override fun setVolume(volume: Float) {
        defaultVolume = volume
        current?.let {
            it.volume = volume
            send("set_property", "volume", volume.coerceIn(0f, 1f) * 100.0)
        }
    }

    override fun stop() {
        val track = current ?: return
        current = null
        track.timeout.stop()
        send("stop")
        track.deleteTemporary()
    }

    override fun close() {
        if (closed) return
        closed = true
        stop()
        send("quit")
        synchronized(processLock) {
            closeProcess()
        }
    }

    private fun ensureProcess(): Boolean {
        synchronized(processLock) {
            if (closed) return false
            if (process?.isAlive == true && channel?.isOpen == true && output != null) return true
            closeProcess()
            val dir = try {
                Files.createTempDirectory("nocturn-mpv-")
            } catch (_: Exception) {
                return false
            }
            val socket = dir.resolve("ipc.sock")
            val command = listOf(
                "mpv", "--no-config", "--no-video", "--idle=yes", "--no-terminal",
                "--really-quiet", "--audio-display=no", "--audio-client-name=Nocturn",
                "--input-ipc-server=$socket",
            )
            val child = try {
                ProcessBuilder(command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            } catch (_: Exception) {
                deleteTree(dir)
                return false
            }
            process = child
            socketDirectory = dir
            var opened: SocketChannel? = null
            val address = UnixDomainSocketAddress.of(socket)
            repeat(80) {
                if (opened == null) {
                    try {
                        val candidate = SocketChannel.open(StandardProtocolFamily.UNIX)
                        candidate.connect(address)
                        opened = candidate
                    } catch (_: Exception) {
                        Thread.sleep(50)
                    }
                }
            }
            if (opened == null) {
                closeProcess()
                return false
            }
            channel = opened
            output = Channels.newOutputStream(opened)
            reader = Thread({ readLoop(opened) }, "nocturn-mpv-reader").apply {
                isDaemon = true
                start()
            }
            listOf(
                1 to "time-pos",
                2 to "duration",
                3 to "eof-reached",
                4 to "pause",
            ).forEach { (id, name) ->
                send("observe_property", id, name)
            }
            return true
        }
    }

    private fun readLoop(source: SocketChannel) {
        try {
            BufferedReader(InputStreamReader(Channels.newInputStream(source), Charsets.UTF_8)).use { reader ->
                while (!closed) {
                    val line = reader.readLine() ?: break
                    handleLine(line)
                }
            }
        } catch (_: Exception) {
            // The process/socket is cleaned up below; a live track gets an error callback.
        } finally {
            if (!closed) {
                current?.finish(false)
                synchronized(processLock) { closeProcess() }
            }
        }
    }

    private fun handleLine(line: String) {
        val event = try {
            Json.parseToJsonElement(line).jsonObject
        } catch (_: Exception) {
            return
        }
        val name = event.stringValue("event") ?: return
        val track = current
        when (name) {
            "property-change" -> if (track != null) {
                when (event["id"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()) {
                    1 -> {
                        track.positionMs = event["data"]?.jsonPrimitive?.doubleOrNull
                            ?.let { (it * 1000.0).roundToLong() } ?: track.positionMs
                        report(track)
                    }
                    2 -> {
                        track.durationMs = event["data"]?.jsonPrimitive?.doubleOrNull
                            ?.let { (it * 1000.0).roundToLong() } ?: track.durationMs
                        report(track)
                    }
                    3 -> {
                        if (event["data"]?.jsonPrimitive?.contentOrNull == "true") {
                            track.finish(true)
                        }
                    }
                    4 -> {
                        val paused = event["data"]?.jsonPrimitive?.contentOrNull == "true"
                        track.playing = track.loaded && !paused
                        report(track)
                    }
                }
            }
            "file-loaded" -> if (track != null) {
                track.loaded = true
                report(track)
            }
            "playback-restart" -> if (track != null) {
                track.loaded = true
                track.playing = true
                report(track)
            }
            "end-file" -> if (track != null) {
                when (event.stringValue("reason")) {
                    "eof" -> track.finish(true)
                    "error" -> track.finish(false)
                    else -> Unit
                }
            }
        }
    }

    private fun report(track: MpvTrack) {
        if (current !== track) return
        val progress = AudioProgress(
            positionMs = track.positionMs,
            durationMs = track.durationMs,
            playing = track.playing,
            discontinuity = track.seekRevision,
            speed = track.speed,
        )
        SwingUtilities.invokeLater {
            if (current !== track) return@invokeLater
            if (track.playing) track.timeout.restart() else if (track.loaded) track.timeout.stop()
            track.onUpdate(progress)
        }
    }

    private fun send(vararg args: Any): Boolean {
        val payload = buildJsonObject {
            put("command", buildJsonArray {
                args.forEach { arg ->
                    when (arg) {
                        is String -> add(JsonPrimitive(arg))
                        is Boolean -> add(JsonPrimitive(arg))
                        is Number -> add(JsonPrimitive(arg))
                        else -> add(JsonPrimitive(arg.toString()))
                    }
                }
            })
        }.toString() + "\n"
        return synchronized(writeLock) {
            try {
                val stream = output ?: return@synchronized false
                stream.write(payload.toByteArray(Charsets.UTF_8))
                stream.flush()
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun mpvTarget(uri: URI): String =
        if (uri.scheme == "file") Path.of(uri).toString() else uri.toString()

    private fun closeProcess() {
        runCatching { output?.close() }
        runCatching { channel?.close() }
        output = null
        channel = null
        process?.let { child ->
            child.destroy()
            if (!child.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                child.destroyForcibly()
            }
        }
        process = null
        reader = null
        socketDirectory?.let(::deleteTree)
        socketDirectory = null
    }

    private fun deleteTree(directory: Path) {
        runCatching {
            Files.walk(directory).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    private inner class MpvTrack(
        val onUpdate: (AudioProgress) -> Unit,
        val onEnd: () -> Unit,
        val onError: () -> Unit,
        val temporaryFile: Path?,
        volume: Float,
        speed: Float,
    ) {
        @Volatile var positionMs = 0L
        @Volatile var durationMs = 0L
        @Volatile var playing = false
        @Volatile var loaded = false
        @Volatile var speed = speed
        @Volatile var volume = volume
        @Volatile var seekRevision = 0L
        @Volatile var completed = false
        val timeout = Timer(15_000) {
            if (current === this) finish(false)
        }.apply { isRepeats = false }

        fun finish(success: Boolean) {
            if (completed) return
            completed = true
            timeout.stop()
            if (current === this) current = null
            deleteTemporary()
            send("stop")
            SwingUtilities.invokeLater {
                if (success) onEnd() else onError()
            }
        }

        fun deleteTemporary() {
            temporaryFile?.toFile()?.let { file ->
                if (!file.delete() && file.exists()) file.deleteOnExit()
            }
        }
    }

    private fun JsonObject.stringValue(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull
}
