package dev.nocturn.desktop

import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.AlbumSummary
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.Song as UiSong
import dev.nocturn.localapi.client.Song as ApiSong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Combines `/artists` (identity and hot songs), `/artist/detail` (description and cover),
 * `/artist/album` and `/artist/follow/count` into the shared artist model. Enrichment failures
 * leave the identity/hot-song response usable, matching the upstream client contract.
 */
internal fun parseArtistDetail(
    artistBody: JsonObject?,
    detailBody: JsonObject?,
    albumBody: JsonObject?,
    followCountBody: JsonObject? = null,
): ArtistDetail? {
    val identity = firstArtistObject(
        artistBody?.jsonObj("artist"),
        artistBody?.jsonObj("data")?.jsonObj("artist"),
    )
    val enrichment = firstArtistObject(
        detailBody?.jsonObj("data")?.jsonObj("artist"),
        detailBody?.jsonObj("artist"),
        detailBody?.jsonObj("data"),
    )
    val artist = identity ?: enrichment ?: return null
    val id = artist.jsonLong("id")?.takeIf { it > 0 } ?: return null
    val name = artist.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val hotSongs = parseUiSongs(artistBody?.jsonArray("hotSongs") ?: artistBody?.jsonArray("songs"))
    val albums = parseArtistAlbums(
        albumBody?.jsonArray("hotAlbums")
            ?: albumBody?.jsonArray("albums")
            ?: albumBody?.jsonObj("data")?.jsonArray("hotAlbums")
            ?: albumBody?.jsonObj("data")?.jsonArray("albums"),
    )
    val avatar = identity?.string("picUrl") ?: identity?.string("avatarUrl")
        ?: identity?.string("img1v1Url") ?: identity?.string("avatar")
        ?: enrichment?.string("picUrl") ?: enrichment?.string("avatarUrl")
        ?: enrichment?.string("img1v1Url") ?: enrichment?.string("avatar")
    val briefDescription = enrichment?.string("briefDesc")
        ?: enrichment?.string("briefDescription")
        ?: identity?.string("briefDesc") ?: identity?.string("briefDescription")
    val followData = followCountBody?.jsonObj("data") ?: followCountBody
    val fansCount = listOfNotNull(
        followData?.jsonLong("fansCnt"),
        followData?.jsonLong("fansCount"),
        enrichment?.jsonLong("fansCount"),
        identity?.jsonLong("fansCount"),
    ).firstOrNull() ?: 0L
    return ArtistDetail(
        id = id,
        name = name,
        avatarUrl = avatar?.trim()?.takeIf { it.isNotEmpty() },
        coverUrl = (enrichment?.string("cover") ?: identity?.string("cover"))
            ?.trim()?.takeIf { it.isNotEmpty() },
        briefDescription = briefDescription?.trim()?.takeIf { it.isNotEmpty() },
        albumCount = (identity?.jsonInt("albumSize") ?: enrichment?.jsonInt("albumSize") ?: albums.size)
            .coerceAtLeast(0),
        songCount = (identity?.jsonInt("musicSize") ?: enrichment?.jsonInt("musicSize") ?: hotSongs.size)
            .coerceAtLeast(0),
        fansCount = fansCount.coerceAtLeast(0L),
        hotSongs = hotSongs,
        albums = albums,
    )
}

private fun firstArtistObject(vararg candidates: JsonObject?): JsonObject? =
    candidates.firstOrNull { it != null && it.jsonLong("id") != null && it.string("name") != null }

internal fun parseUiSongs(value: JsonElement?): List<UiSong> = when (value) {
    is JsonArray -> value.mapNotNull { element ->
        (element as? JsonObject)?.let(ApiSong::fromJson)?.let(::toUiSong)
    }.distinctBy { it.id }
    is JsonObject -> parseUiSongs(
        value["songs"] ?: value["data"] ?: value["tracks"],
    )
    else -> emptyList()
}

private fun toUiSong(song: ApiSong): UiSong = UiSong(
    id = song.id,
    name = song.name,
    artists = song.artists.map { ArtistRef(it.id, it.name) },
    album = song.album?.let { AlbumRef(it.id, it.name, it.coverUrl) },
    durationMs = song.durationMs,
    fee = song.fee,
    coverUrl = song.album?.coverUrl,
)

private fun parseArtistAlbums(value: JsonElement?): List<AlbumSummary> = when (value) {
    is JsonArray -> value.mapNotNull { element ->
        (element as? JsonObject)?.let(::parseArtistAlbum)
    }.distinctBy { it.id }
    is JsonObject -> parseArtistAlbums(value["albums"] ?: value["hotAlbums"])
    else -> emptyList()
}

private fun parseArtistAlbum(value: JsonObject): AlbumSummary? {
    val id = value.jsonLong("id")?.takeIf { it > 0 } ?: return null
    val name = value.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val artists = parseUiArtists(value["artists"] ?: value["artist"])
    return AlbumSummary(
        id = id,
        name = name,
        coverUrl = value.string("picUrl")?.trim()?.takeIf { it.isNotEmpty() },
        artistText = artists.joinToString(" / ") { it.name },
        trackCount = (value.jsonInt("size") ?: value.jsonInt("trackCount") ?: 0).coerceAtLeast(0),
        publishTime = (value.jsonLong("publishTime") ?: 0L).coerceAtLeast(0L),
    )
}

internal fun parseUiArtists(value: JsonElement?): List<ArtistRef> {
    val elements = when (value) {
        is JsonArray -> value
        is JsonObject -> JsonArray(listOf(value))
        else -> return emptyList()
    }
    return elements.mapNotNull { element ->
        when (element) {
            is JsonObject -> {
                val name = element.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                ArtistRef(element.jsonLong("id") ?: element.jsonLong("userId") ?: 0L, name)
            }
            is JsonPrimitive -> element.takeIf { it.isString }?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }?.let { ArtistRef(0L, it) }
            else -> null
        }
    }
}

private fun JsonObject.jsonObj(key: String): JsonObject? = get(key) as? JsonObject
private fun JsonObject.jsonArray(key: String): JsonArray? = get(key) as? JsonArray
private fun JsonObject.jsonLong(key: String): Long? =
    (get(key) as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
private fun JsonObject.jsonInt(key: String): Int? =
    (get(key) as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
