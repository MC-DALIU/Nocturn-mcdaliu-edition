package dev.nocturn.desktop

import dev.nocturn.app.data.model.AlbumDetail
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Normalizes `/album`; newer responses keep the actual tracklist at the root. */
internal fun parseAlbumDetail(body: JsonObject): AlbumDetail? {
    val album = body.jsonObj("album") ?: return null
    val id = album.jsonLong("id")?.takeIf { it > 0 } ?: return null
    val name = album.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val artists = parseUiArtists(album["artists"] ?: album["artist"])
    val nestedSongs = album.jsonArray("songs")
    val songs = parseUiSongs(
        nestedSongs?.takeIf { it.isNotEmpty() } ?: body.jsonArray("songs"),
    )
    return AlbumDetail(
        id = id,
        name = name,
        coverUrl = album.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() },
        artists = artists,
        artistText = artists.joinToString(" / ") { it.name },
        publishTime = (album.jsonLong("publishTime") ?: 0L).coerceAtLeast(0L),
        company = album.string("company")?.trim()?.takeIf { it.isNotEmpty() },
        description = album.string("description")?.trim()?.takeIf { it.isNotEmpty() },
        songs = songs,
    )
}

private fun JsonObject.jsonObj(key: String): JsonObject? = get(key) as? JsonObject
private fun JsonObject.jsonArray(key: String): JsonArray? = get(key) as? JsonArray
private fun JsonObject.jsonLong(key: String): Long? =
    (get(key) as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
