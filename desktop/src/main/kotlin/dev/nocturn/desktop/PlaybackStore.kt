package dev.nocturn.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

internal data class PlaybackState(
    val queue: List<Track> = emptyList(),
    val current: Track? = null,
    val positionMs: Long = 0L,
    val volume: Float = 0.65f,
    val muted: Boolean = false,
    val speed: Float = 1f,
    val mode: PlayMode = PlayMode.Order,
)

/** State changes that should trigger an immediate save; position is saved periodically. */
internal data class PlaybackSaveTrigger(
    val currentKey: String?,
    val queue: List<Track>,
    val playing: Boolean,
    val loading: Boolean,
    val volume: Float,
    val muted: Boolean,
    val speed: Float,
    val mode: PlayMode,
)

internal class PlaybackStore(
    private val file: File,
    private val onFailure: () -> Unit,
) : AutoCloseable {
    private val writes = Channel<PlaybackState>(Channel.CONFLATED)
    private val writer = CoroutineScope(Dispatchers.IO).launch {
        for (snapshot in writes) {
            try {
                file.absoluteFile.parentFile?.mkdirs()
                val temp = Files.createTempFile(file.absoluteFile.parentFile.toPath(), "playback-", ".tmp")
                try {
                    Files.writeString(temp, snapshot.encode())
                    Files.move(temp, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                } finally {
                    Files.deleteIfExists(temp)
                }
            } catch (_: Exception) {
                javax.swing.SwingUtilities.invokeLater(onFailure)
            }
        }
    }

    fun load(): PlaybackState? = runCatching {
        if (!file.isFile) return@runCatching null
        decodePlaybackState(file.readText())
    }.getOrNull()

    fun save(state: PlaybackState) {
        writes.trySend(state)
    }

    override fun close() {
        writes.close()
        runBlocking { withTimeoutOrNull(1500) { writer.join() } }
    }
}

private fun Track.encodeTrack(): JsonObject = buildJsonObject {
    file?.let { put("file", it.absolutePath) }
    id?.let { put("id", it.toString()) }
    put("title", title)
    put("artist", artist)
    put("album", album)
    put("duration", durationMs)
    cover?.let { put("cover", it) }
    fee?.let { put("fee", it) }
    if (artists.isNotEmpty()) put("artists", buildJsonArray {
        artists.forEach { artist ->
            add(buildJsonObject {
                put("id", artist.id)
                put("name", artist.name)
            })
        }
    })
}

private fun decodeTrack(value: JsonObject): Track? {
    val filePath = value.string("file")
    val id = value.string("id")?.toLongOrNull()?.takeIf { it > 0L }
    if (filePath != null) {
        val local = File(filePath)
        return Track(
            title = value.string("title")?.ifBlank { local.nameWithoutExtension } ?: local.nameWithoutExtension,
            artist = value.string("artist").orEmpty().ifBlank { "本地音乐 · " + local.extension.uppercase() },
            durationMs = value.string("duration")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            cover = mediaUri(value.string("cover"))?.toString(),
            id = null,
            file = local,
            album = value.string("album").orEmpty(),
            fee = value.string("fee")?.toIntOrNull(),
            artists = value.objects("artists").mapNotNull { artist ->
                val name = artist.string("name") ?: return@mapNotNull null
                dev.nocturn.app.data.model.ArtistRef(artist.string("id")?.toLongOrNull() ?: 0L, name)
            },
        )
    }
    if (id == null) return null
    return Track(
        title = value.string("title").orEmpty(),
        artist = value.string("artist").orEmpty(),
        durationMs = value.string("duration")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
        cover = mediaUri(value.string("cover"))?.toString(),
        id = id,
        album = value.string("album").orEmpty(),
        fee = value.string("fee")?.toIntOrNull(),
        artists = value.objects("artists").mapNotNull { artist ->
            val name = artist.string("name") ?: return@mapNotNull null
            dev.nocturn.app.data.model.ArtistRef(artist.string("id")?.toLongOrNull() ?: 0L, name)
        },
    )
}

private fun PlaybackState.encode(): String = buildJsonObject {
    put("version", 1)
    put("queue", JsonArray(queue.map { it.encodeTrack() }))
    current?.let { put("current", it.encodeTrack()) }
    put("positionMs", positionMs.coerceAtLeast(0L))
    put("volume", volume.coerceIn(0f, 1f))
    put("muted", muted)
    put("speed", speed.coerceIn(0.5f, 2f))
    put("mode", mode.name)
}.toString()

private fun decodePlaybackState(text: String): PlaybackState? = runCatching {
    val data = Json.parseToJsonElement(text) as? JsonObject ?: return@runCatching null
    val queue = data.objects("queue").mapNotNull(::decodeTrack)
    val current = (data["current"] as? JsonObject)?.let(::decodeTrack)
    val positionMs = (data["positionMs"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val volume = (data["volume"] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.65f
    val muted = (data["muted"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: false
    val speed = (data["speed"] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull()?.coerceIn(0.5f, 2f) ?: 1f
    val mode = data.string("mode")?.let { name -> PlayMode.entries.firstOrNull { it.name == name } } ?: PlayMode.Order
    PlaybackState(queue, current, positionMs, volume, muted, speed, mode)
}.getOrNull()
