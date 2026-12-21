package dev.nocturn.desktop

import java.io.File
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class AudioCacheTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun source(name: String, bytes: Int): File =
        temporary.newFile(name).apply { writeBytes(ByteArray(bytes) { 1 }) }

    private fun track(id: Long) = Track("歌曲 $id", "歌手", id = id)

    @Test
    fun storesAndLooksUpRemoteAudio() {
        val cache = AudioCache(File(temporary.root, "audio")) { 1024 }
        val uri = URI("https://example.invalid/audio.mp3")
        val stored = assertNotNull(cache.store(track(1), trial = false, uri, source("one.mp3", 8)))
        assertTrue(stored.isFile)
        val found = assertNotNull(cache.lookup(track(1), trial = false, uri))
        assertTrue(found.isFile)
        assertNull(cache.lookup(track(1), trial = true, uri))
    }

    @Test
    fun evictsLeastRecentlyUsedEntryWhenLimitIsExceeded() {
        var limit = 12L
        val cache = AudioCache(File(temporary.root, "audio")) { limit }
        val uri = URI("https://example.invalid/audio.mp3")
        cache.store(track(1), false, uri, source("a.mp3", 6))
        Thread.sleep(30)
        cache.store(track(2), false, uri, source("b.mp3", 6))
        Thread.sleep(30)
        cache.lookup(track(1), false, uri)
        Thread.sleep(30)
        cache.store(track(3), false, uri, source("c.mp3", 6))

        assertNotNull(cache.lookup(track(1), false, uri))
        assertNull(cache.lookup(track(2), false, uri))
        assertNotNull(cache.lookup(track(3), false, uri))

        limit = 0
        cache.enforceLimit()
        assertNull(cache.lookup(track(1), false, uri))
        assertNull(cache.lookup(track(3), false, uri))
    }

    @Test
    fun clearRemovesCachedFiles() {
        val cache = AudioCache(File(temporary.root, "audio")) { 1024 }
        val uri = URI("https://example.invalid/audio.mp3")
        cache.store(track(1), false, uri, source("one.mp3", 4))
        cache.clear()
        assertNull(cache.lookup(track(1), false, uri))
        assertFalse(File(temporary.root, "audio").listFiles().orEmpty().any { it.isFile })
    }
}
