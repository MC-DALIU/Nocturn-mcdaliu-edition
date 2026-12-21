package dev.nocturn.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LikedPlaylistTest {
    private val music = Music { error("unexpected network") }

    @Test
    fun findsTheSpecialLikedPlaylist() {
        val body = Json.parseToJsonElement(
            """
            {
              "playlist": [
                {"id": 1, "name": "普通歌单", "specialType": 0},
                {"id": 2771683721, "name": "MC_DALIU喜欢的音乐", "specialType": 5},
                {"id": 2, "name": "另一个歌单", "specialType": 0}
              ]
            }
            """.trimIndent(),
        ).jsonObject
        assertEquals(2771683721L, music.findLikedPlaylistId(body))
    }

    @Test
    fun returnsNullWhenTheSpecialPlaylistIsAbsent() {
        val body = Json.parseToJsonElement(
            """{"playlist": [{"id": 1, "name": "普通歌单", "specialType": 0}]}""",
        ).jsonObject
        assertNull(music.findLikedPlaylistId(body))
    }
}
