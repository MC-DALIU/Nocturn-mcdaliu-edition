package dev.nocturn.desktop

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

internal data class LibraryData(
    val liked: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val local: List<Track> = emptyList(),
    val searches: List<String> = emptyList(),
    val dark: Boolean = true,
    val renderMode: String = defaultRenderMode(),
    val freeListenEntryUnlocked: Boolean = false,
    val autoClaimFreeListen: Boolean = false,
    val cacheLimitMb: Int = 512,
    val renderModeExplicit: Boolean = false,
    val rememberLogin: Boolean = true,
    val palette: String = "m3e",
) {
    fun encode() = buildJsonObject {
        put("dark", dark)
        put("renderMode", renderMode)
        put("freeListenEntryUnlocked", freeListenEntryUnlocked)
        put("autoClaimFreeListen", autoClaimFreeListen)
        put("cacheLimitMb", cacheLimitMb)
        put("renderModeExplicit", renderModeExplicit)
        put("rememberLogin", rememberLogin)
        put("palette", palette)
        put("searches", JsonArray(searches.map(::JsonPrimitive)))
        fun encodeTracks(items: List<Track>) = JsonArray(items.map { track ->
            buildJsonObject {
                track.file?.let { put("file", it.absolutePath) }
                track.id?.let { put("id", it.toString()) }
                put("title", track.title)
                put("artist", track.artist)
                put("album", track.album)
                put("duration", track.durationMs)
                track.cover?.let { put("cover", it) }
                track.fee?.let { put("fee", it) }
                if (track.artists.isNotEmpty()) put("artists", buildJsonArray {
                    track.artists.forEach { artist ->
                        add(buildJsonObject {
                            put("id", artist.id)
                            put("name", artist.name)
                        })
                    }
                })
            }
        })
        put("liked", encodeTracks(liked))
        put("recent", encodeTracks(recent))
        put("local", encodeTracks(local))
    }.toString()

    companion object {
        fun decode(text: String): LibraryData {
            val data = Json.parseToJsonElement(text).jsonObject
            fun tracks(key: String) = data.objects(key).mapNotNull { value ->
                value.string("file")?.let { return@mapNotNull Track.local(File(it)) }
                val id = value.string("id")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                Track(value.string("title").orEmpty(), value.string("artist").orEmpty(),
                    value.string("duration")?.toLongOrNull() ?: 0L, mediaUri(value.string("cover"))?.toString(),
                    id = id, album = value.string("album").orEmpty(), fee = value.string("fee")?.toIntOrNull(),
                    artists = value.objects("artists").mapNotNull { artist ->
                        val name = artist.string("name") ?: return@mapNotNull null
                        dev.nocturn.app.data.model.ArtistRef(artist.string("id")?.toLongOrNull() ?: 0L, name)
                    })
            }.distinctBy { it.key }
            return LibraryData(tracks("liked"), tracks("recent"), tracks("local"),
                (data["searches"] as? JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull },
                data.string("dark") != "false",
                data.string("renderMode")?.uppercase()?.takeIf {
                    it == RENDER_MODE_SOFTWARE || it == RENDER_MODE_OPENGL
                } ?: defaultRenderMode(),
                data.string("freeListenEntryUnlocked")?.toBooleanStrictOrNull() ?: false,
                data.string("autoClaimFreeListen")?.toBooleanStrictOrNull() ?: false,
                data.string("cacheLimitMb")?.toIntOrNull()?.coerceIn(128, 8192) ?: 512,
                data.string("renderModeExplicit")?.toBooleanStrictOrNull() ?: false,
                data.string("rememberLogin")?.toBooleanStrictOrNull() ?: true,
                data.string("palette")?.takeIf { key -> paletteOptions.any { it.id == key } } ?: "m3e")
        }
    }
}

internal const val RENDER_MODE_SOFTWARE = "SOFTWARE"
internal const val RENDER_MODE_OPENGL = "OPENGL"

// Serialize snapshots on one writer. No authentication state or stream addresses enter this file.
internal class LibraryStore(
    private val file: File,
    onFailure: () -> Unit,
) : AutoCloseable {
    var data by mutableStateOf(runCatching {
        if (file.exists()) LibraryData.decode(file.readText()) else LibraryData()
    }.getOrElse {
        onFailure()
        LibraryData()
    })
        private set
    private val writes = Channel<LibraryData>(Channel.CONFLATED)
    private val writer = CoroutineScope(Dispatchers.IO).launch {
        for (snapshot in writes) {
            try {
                file.parentFile.mkdirs()
                val temp = Files.createTempFile(file.parentFile.toPath(), "library-", ".tmp")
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

    fun save(value: LibraryData) {
        data = value
        writes.trySend(value)
    }

    fun toggle(track: Track) {
        val remaining = data.liked.filterNot { it.key == track.key }
        save(data.copy(liked = if (remaining.size == data.liked.size) listOf(track) + remaining else remaining))
    }

    fun played(track: Track) {
        save(data.copy(recent = (listOf(track) + data.recent).distinctBy { it.key }.take(200)))
    }

    override fun close() {
        writes.close()
        runBlocking { withTimeoutOrNull(1000) { writer.join() } }
    }
}
