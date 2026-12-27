package dev.nocturn.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SearchTest {
    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun parsesPlaylistAlbumAndArtistSearchCollections() {
        val playlists = parseSearchCollectionsPage(
            json(
                """
                {"code":200,"result":{"playlistCount":12,"hasMore":true,"playlists":[
                  {"id":7,"name":"周杰伦歌单","coverImgUrl":"http://img/a.jpg","trackCount":30,
                   "creator":{"nickname":"小宋"}}
                ]}}
                """.trimIndent(),
            ),
            SearchTab.Playlists,
            offset = 0,
        )
        assertEquals(12, playlists.total)
        assertEquals(1, playlists.items.size)
        assertEquals("周杰伦歌单", playlists.items.single().name)
        assertEquals("小宋 · 30 首", playlists.items.single().subtitle)
        assertEquals(1, playlists.nextOffset)

        val albums = parseSearchCollectionsPage(
            json(
                """
                {"code":200,"result":{"albumCount":1,"albums":[
                  {"id":9,"name":"太阳之子","picUrl":"https://img/a.jpg","artists":[{"name":"周杰伦"}]}
                ]}}
                """.trimIndent(),
            ),
            SearchTab.Albums,
            offset = 0,
        )
        assertEquals("周杰伦", albums.items.single().subtitle)
        assertEquals(null, albums.nextOffset)

        val artists = parseSearchCollectionsPage(
            json(
                """
                {"code":200,"result":{"artistCount":1,"artists":[
                  {"id":6452,"name":"周杰伦","picUrl":"https://img/a.jpg","albumSize":49,"musicSize":591}
                ]}}
                """.trimIndent(),
            ),
            SearchTab.Artists,
            offset = 0,
        )
        val artist = assertNotNull(artists.items.singleOrNull())
        assertEquals("周杰伦", artist.name)
        assertTrue(artist.subtitle.contains("49 张专辑"))
    }
}
