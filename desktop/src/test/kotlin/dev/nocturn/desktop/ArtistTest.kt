package dev.nocturn.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ArtistTest {
    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun artistDetailMergesIdentityDescriptionAlbumsAndFollowCount() {
        val artistBody = json(
            """
            {
              "code": 200,
              "artist": {
                "id": 6452, "name": "周杰伦",
                "picUrl": "https://p3.music.126.net/avatar.jpg",
                "albumSize": 49, "musicSize": 591, "briefDesc": "周杰伦简介"
              },
              "hotSongs": [
                {"id": 347230, "name": "海阔天空", "ar": [{"id": 6452, "name": "周杰伦"}], "dt": 326000}
              ]
            }
            """.trimIndent(),
        )
        val detailBody = json(
            """
            {
              "code": 200,
              "data": {"artist": {
                "id": 6452, "name": "周杰伦",
                "cover": "http://p3.music.126.net/cover.jpg",
                "avatar": "http://p4.music.126.net/avatar-detail.jpg",
                "briefDesc": "更完整的周杰伦简介"
              }}
            }
            """.trimIndent(),
        )
        val albumBody = json(
            """
            {
              "code": 200,
              "hotAlbums": [
                {"id": 403900711, "name": "太阳之子", "picUrl": "https://p3.music.126.net/album.jpg",
                 "size": 13, "publishTime": 1774409488576, "artists": [{"id": 6452, "name": "周杰伦"}]}
              ]
            }
            """.trimIndent(),
        )
        val followBody = json("""{"code":200,"data":{"fansCnt":19344097,"followCnt":0}}""")

        val detail = assertNotNull(parseArtistDetail(artistBody, detailBody, albumBody, followBody))
        assertEquals(6452L, detail.id)
        assertEquals("周杰伦", detail.name)
        assertEquals("https://p3.music.126.net/avatar.jpg", detail.avatarUrl)
        assertEquals("更完整的周杰伦简介", detail.briefDescription)
        assertEquals(49, detail.albumCount)
        assertEquals(591, detail.songCount)
        assertEquals(19_344_097L, detail.fansCount)
        assertEquals(1, detail.hotSongs.size)
        assertEquals("海阔天空", detail.hotSongs.single().name)
        assertEquals(1, detail.albums.size)
        assertEquals("太阳之子", detail.albums.single().name)
    }

    @Test
    fun artistWithoutFollowCountStillParses() {
        val artistBody = json(
            """{"code":200,"artist":{"id":6452,"name":"周杰伦"},"hotSongs":[]}""",
        )
        val detail = assertNotNull(parseArtistDetail(artistBody, null, null, null))
        assertEquals(0L, detail.fansCount)
        assertEquals(0, detail.albums.size)
    }

    @Test
    fun artistSongsPageReportsNextOffsetAndTotal() {
        val body = json(
            """
            {
              "code": 200, "more": true, "total": 589,
              "songs": [
                {"id": 347230, "name": "海阔天空", "ar": [{"id": 6452, "name": "周杰伦"}], "dt": 326000}
              ]
            }
            """.trimIndent(),
        )
        val page = parseArtistSongsPage(body, offset = 0)
        assertEquals(589, page.total)
        assertEquals(1, page.tracks.size)
        assertEquals(1, page.nextOffset)
    }

    @Test
    fun albumDetailUsesNestedOrRootSongs() {
        val body = json(
            """
            {
              "code": 200,
              "album": {
                "id": 403900711, "name": "太阳之子",
                "picUrl": "https://p3.music.126.net/cover.jpg",
                "publishTime": 1774409488576, "company": "杰威尔",
                "artists": [{"id": 6452, "name": "周杰伦"}]
              },
              "songs": [
                {"id": 3448159511, "name": "太阳之子", "ar": [{"id": 6452, "name": "周杰伦"}], "dt": 297371}
              ]
            }
            """.trimIndent(),
        )
        val detail = assertNotNull(parseAlbumDetail(body))
        assertEquals("太阳之子", detail.name)
        assertEquals("周杰伦", detail.artistText)
        assertEquals("杰威尔", detail.company)
        assertEquals(1, detail.songs.size)
        assertEquals(3448159511L, detail.songs.single().id)
    }
}
