package dev.nocturn.desktop

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal enum class SearchTab(val label: String) {
    Songs("单曲"),
    Playlists("歌单"),
    Albums("专辑"),
    Artists("歌手"),
}

internal data class SearchCollection(
    val kind: SearchTab,
    val id: Long,
    val name: String,
    val subtitle: String,
    val cover: String?,
)

internal data class SearchCollectionPage(
    val items: List<SearchCollection>,
    val nextOffset: Int?,
    val total: Int,
)

internal fun parseSearchCollectionsPage(
    body: JsonObject,
    tab: SearchTab,
    offset: Int,
): SearchCollectionPage {
    val root = body.success()
    val result = (root["result"] as? JsonObject) ?: (root["data"] as? JsonObject) ?: root
    val elements = when (tab) {
        SearchTab.Playlists -> result.array("playlists")
        SearchTab.Albums -> result.array("albums")
        SearchTab.Artists -> result.array("artists")
        SearchTab.Songs -> emptyList()
    }
    val items = elements.mapNotNull { element ->
        (element as? JsonObject)?.let { parseSearchCollection(it, tab) }
    }.distinctBy { it.id }
    val total = when (tab) {
        SearchTab.Playlists -> result.int("playlistCount")
        SearchTab.Albums -> result.int("albumCount")
        SearchTab.Artists -> result.int("artistCount")
        SearchTab.Songs -> null
    } ?: items.size
    val moreField = result["hasMore"] ?: result["more"]
    val hasMore = (moreField as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
        ?: (offset + items.size < total)
    val next = (offset + items.size).takeIf {
        items.isNotEmpty() && hasMore && it <= 100_000
    }
    return SearchCollectionPage(items, next, total)
}

private fun parseSearchCollection(item: JsonObject, tab: SearchTab): SearchCollection? {
    val id = item.long("id")?.takeIf { it > 0 } ?: return null
    val name = item.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val cover = mediaUri(
        item.string("coverImgUrl") ?: item.string("picUrl") ?: item.string("cover"),
    )?.toString()
    val subtitle = when (tab) {
        SearchTab.Playlists -> {
            val creator = (item["creator"] as? JsonObject)?.string("nickname")
            val count = item.int("trackCount")?.let { "$it 首" }
            listOfNotNull(creator?.takeIf { it.isNotBlank() }, count).joinToString(" · ")
                .ifBlank { "歌单" }
        }
        SearchTab.Albums -> {
            val artists = (item["artists"] as? JsonArray).orEmpty().mapNotNull { element ->
                (element as? JsonObject)?.string("name")?.trim()?.takeIf { it.isNotEmpty() }
            }
            artists.joinToString(" / ").ifBlank { "专辑" }
        }
        SearchTab.Artists -> {
            val albums = item.int("albumSize")?.let { "$it 张专辑" }
            val songs = item.int("musicSize")?.let { "${it} 首歌曲" }
            listOfNotNull(albums, songs).joinToString(" · ").ifBlank { "歌手" }
        }
        SearchTab.Songs -> ""
    }
    return SearchCollection(tab, id, name, subtitle, cover)
}

private fun JsonObject.array(key: String): List<JsonObject> =
    (get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
private fun JsonObject.long(key: String): Long? =
    (get(key) as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
private fun JsonObject.int(key: String): Int? =
    (get(key) as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
