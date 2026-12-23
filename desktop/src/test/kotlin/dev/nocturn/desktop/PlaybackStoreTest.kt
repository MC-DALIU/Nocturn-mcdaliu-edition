package dev.nocturn.desktop

import dev.nocturn.app.data.model.ArtistRef
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.assertFalse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class PlaybackStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun persistsQueueTrackPositionAndSettings() {
        val file = File(temporary.root, "playback.json")
        val queue = listOf(
            Track("第一首", "歌手 A", 120_000, "https://example.com/a.jpg", id = 11L, album = "专辑",
                artists = listOf(ArtistRef(11L, "歌手 A"))),
            Track("第二首", "歌手 B", 180_000, id = 22L),
        )
        val expected = PlaybackState(
            queue = queue,
            current = queue[1],
            positionMs = 42_000L,
            volume = 0.4f,
            muted = false,
            speed = 1.5f,
            mode = PlayMode.Loop,
        )
        val store = PlaybackStore(file) {}
        store.save(expected)
        store.close()

        val reader = PlaybackStore(file) {}
        val loaded = reader.load()
        reader.close()
        requireNotNull(loaded)
        assertEquals(listOf("第一首", "第二首"), loaded.queue.map { it.title })
        assertEquals(22L, loaded.current?.id)
        assertEquals(42_000L, loaded.positionMs)
        assertEquals(0.4f, loaded.volume)
        assertEquals(1.5f, loaded.speed)
        assertEquals(PlayMode.Loop, loaded.mode)
        assertEquals(listOf(ArtistRef(11L, "歌手 A")), loaded.queue.first().artists)
    }

    @Test
    fun missingOrCorruptStateLoadsAsNull() {
        val file = File(temporary.root, "missing.json")
        val store = PlaybackStore(file) {}
        assertNull(store.load())
        file.writeText("{not json")
        assertNull(store.load())
        store.close()
    }

    @Test
    fun restoresQueuePositionAndSettingsWithoutStartingAudio() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val player = DesktopPlayer(scope, Music { error("unexpected network") }, {}) { emptyList() }
        try {
            val queue = listOf(
                Track("第一首", "歌手 A", 120_000, id = 11L),
                Track("第二首", "歌手 B", 180_000, id = 22L),
            )
            player.restorePlayback(
                PlaybackState(
                    queue = queue,
                    current = queue[1],
                    positionMs = 42_000L,
                    volume = 0.4f,
                    muted = true,
                    speed = 1.5f,
                    mode = PlayMode.Single,
                ),
            )
            assertEquals(queue, player.queue)
            assertEquals(22L, player.current?.id)
            assertEquals(42_000L, player.positionMs)
            assertEquals(0.4f, player.volume, 0.0001f)
            assertTrue(player.muted)
            assertEquals(1.5f, player.speed, 0.0001f)
            assertEquals(PlayMode.Single, player.mode)
            assertFalse(player.playing)
        } finally {
            player.close()
            scope.cancel()
        }
    }

    @Test
    fun legacyWasPlayingFlagDoesNotStartPlayback() {
        val file = File(temporary.root, "legacy-playback.json")
        file.writeText(
            """
            {"version":1,"queue":[{"id":"11","title":"第一首","artist":"歌手 A","duration":120000}],
             "current":{"id":"11","title":"第一首","artist":"歌手 A","duration":120000},
             "positionMs":42000,"volume":0.4,"muted":false,"speed":1.0,"mode":"Loop","wasPlaying":true}
            """.trimIndent(),
        )
        val store = PlaybackStore(file) {}
        val loaded = requireNotNull(store.load())
        store.close()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val player = DesktopPlayer(scope, Music { error("unexpected network") }, {}) { emptyList() }
        try {
            player.restorePlayback(loaded)
            assertEquals(11L, player.current?.id)
            assertEquals(42_000L, player.positionMs)
            assertEquals(PlayMode.Loop, player.mode)
            assertFalse(player.playing)
        } finally {
            player.close()
            scope.cancel()
        }
    }

    @Test
    fun restoreLoadsLocalLyricsWhileStayingPaused() = runBlocking {
        val audio = temporary.newFile("restore.wav")
        temporary.newFile("restore.lrc").writeText("[00:01.00]第一行\n[00:03.00]第二行")
        val track = Track.local(audio)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val player = DesktopPlayer(scope, Music { error("unexpected network") }, {}) { emptyList() }
        try {
            player.restorePlayback(PlaybackState(queue = listOf(track), current = track, positionMs = 1000))
            withTimeout(3_000) {
                while (player.lyrics == null) delay(10)
            }
            assertEquals(listOf("第一行", "第二行"), player.lyrics?.lines?.map { it.text })
            assertFalse(player.playing)
        } finally {
            player.close()
            scope.cancel()
        }
    }
}
