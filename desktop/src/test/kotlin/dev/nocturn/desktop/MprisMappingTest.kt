package dev.nocturn.desktop

import org.freedesktop.dbus.DBusPath
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MprisMappingTest {
    private fun state(
        track: Track? = null,
        durationMs: Long = 0L,
        positionMs: Long = 0L,
        playing: Boolean = false,
        loading: Boolean = false,
        active: Boolean = false,
        resumable: Boolean = false,
        volume: Float = 0.5f,
        muted: Boolean = false,
        speed: Float = 1f,
        mode: PlayMode = PlayMode.Order,
        queueSize: Int = 0,
    ) = MprisState(
        track = track,
        durationMs = durationMs,
        positionMs = positionMs,
        playing = playing,
        loading = loading,
        active = active,
        resumable = resumable,
        volume = volume,
        muted = muted,
        speed = speed,
        mode = mode,
        queueSize = queueSize,
    )

    private fun song(
        title: String = "夜曲",
        artist: String = "周杰伦",
        durationMs: Long = 240_000L,
        cover: String? = "https://example.invalid/cover.jpg",
        id: Long? = 123L,
        album: String = "十一月的萧邦",
        file: File? = null,
    ) = Track(title, artist, durationMs, cover, id, file, album)

    @Test
    fun `no current track uses the spec NoTrack path and no other metadata`() {
        val metadata = mprisMetadata(null, durationMs = 5_000L)
        assertEquals(MPRIS_NO_TRACK, metadata.trackId)
        val map = metadata.toDbusMap()
        assertEquals(setOf("mpris:trackid"), map.keys)
        val trackId = map.getValue("mpris:trackid")
        assertEquals("o", trackId.sig)
        assertEquals(MPRIS_NO_TRACK, (trackId.value as DBusPath).path)
    }

    @Test
    fun `metadata maps title artists album cover and length`() {
        val track = song()
        val metadata = mprisMetadata(track, durationMs = 0L)
        assertEquals("/org/mpris/MediaPlayer2/Track/123", metadata.trackId)
        assertEquals(240_000_000L, metadata.lengthUs)
        assertEquals(listOf("周杰伦"), metadata.artists)
        assertEquals("十一月的萧邦", metadata.album)
        assertEquals(track.cover, metadata.artUrl)

        val map = metadata.toDbusMap()
        assertEquals("o", map.getValue("mpris:trackid").sig)
        assertEquals("/org/mpris/MediaPlayer2/Track/123", (map.getValue("mpris:trackid").value as DBusPath).path)
        assertEquals("x", map.getValue("mpris:length").sig)
        assertEquals(240_000_000L, map.getValue("mpris:length").value)
        assertEquals("夜曲", map.getValue("xesam:title").value)
        assertEquals("as", map.getValue("xesam:artist").sig)
        assertEquals(listOf("周杰伦"), (map.getValue("xesam:artist").value as Array<*>).toList())
        assertEquals("十一月的萧邦", map.getValue("xesam:album").value)
        assertEquals(track.cover, map.getValue("mpris:artUrl").value)
    }

    @Test
    fun `metadata prefers a live duration and omits blank album and cover`() {
        val track = song(album = "  ", cover = " ", durationMs = 1_000L)
        val metadata = mprisMetadata(track, durationMs = 2_000L)
        assertEquals(2_000_000L, metadata.lengthUs)
        assertNull(metadata.album)
        assertNull(metadata.artUrl)
        val map = metadata.toDbusMap()
        assertFalse(map.containsKey("xesam:album"))
        assertFalse(map.containsKey("mpris:artUrl"))
    }

    @Test
    fun `track ids are escaped into valid unique object path segments`() {
        val path = File("/music/01 夜曲.mp3").absolutePath
        val escaped = escapeTrackId(path)
        assertTrue(escaped.matches(Regex("[A-Za-z0-9_]+")), escaped)
        assertEquals(escaped, escapeTrackId(path))
        assertEquals("_2fmusic_2f01_20_e5_a4_9c_e6_9b_b2_2emp3", escapeTrackId(path))
        assertNotEquals(escapeTrackId("a/b"), escapeTrackId("a_b"))
        assertNotEquals(escapeTrackId("a/b"), escapeTrackId("a b"))
        assertEquals("_e4_bd_a0_e5_a5_bd", escapeTrackId("你好"))
        assertEquals("_", escapeTrackId(""))
        assertEquals("42", escapeTrackId("42"))

        val local = Track("Local", "Artist", file = File("/music/a b.mp3"))
        assertEquals("$MPRIS_TRACK_PREFIX/_2fmusic_2fa_20b_2emp3", trackObjectPath(local))
        assertEquals("$MPRIS_TRACK_PREFIX/42", trackObjectPath(song(id = 42L)))
        assertEquals(MPRIS_NO_TRACK, trackObjectPath(null))
        assertTrue(trackObjectPath(local).matches(Regex("/[A-Za-z0-9_/]+")))
    }

    @Test
    fun `playback status covers stopped playing loading paused and failed states`() {
        assertEquals("Stopped", playbackStatus(hasTrack = false, playing = false, loading = false, active = false))
        assertEquals("Stopped", playbackStatus(hasTrack = false, playing = true, loading = true, active = true))
        assertEquals("Playing", playbackStatus(hasTrack = true, playing = true, loading = false, active = true))
        assertEquals("Playing", playbackStatus(hasTrack = true, playing = false, loading = true, active = false))
        assertEquals("Paused", playbackStatus(hasTrack = true, playing = false, loading = false, active = true))
        assertEquals("Paused", playbackStatus(hasTrack = true, playing = false, loading = false, active = false, resumable = true))
        assertEquals("Stopped", playbackStatus(hasTrack = true, playing = false, loading = false, active = false))
        val restored = state(track = song(), active = false, resumable = true).toProperties()
        assertEquals("Paused", restored.playbackStatus)
        assertTrue(restored.canPause)
    }

    @Test
    fun `loop status and shuffle map both ways`() {
        assertEquals("Track", loopStatus(PlayMode.Single))
        assertEquals("Playlist", loopStatus(PlayMode.Loop))
        assertEquals("None", loopStatus(PlayMode.Order))
        assertEquals("None", loopStatus(PlayMode.Shuffle))
        assertTrue(shuffleEnabled(PlayMode.Shuffle))
        assertFalse(shuffleEnabled(PlayMode.Loop))

        assertEquals(PlayMode.Single, modeForLoopStatus("Track", PlayMode.Order))
        assertEquals(PlayMode.Loop, modeForLoopStatus("Playlist", PlayMode.Order))
        assertEquals(PlayMode.Order, modeForLoopStatus("None", PlayMode.Single))
        assertEquals(PlayMode.Shuffle, modeForLoopStatus("None", PlayMode.Shuffle))
        assertNull(modeForLoopStatus("Bogus", PlayMode.Order))

        assertEquals(PlayMode.Shuffle, modeForShuffle(true, PlayMode.Loop))
        assertEquals(PlayMode.Order, modeForShuffle(false, PlayMode.Shuffle))
        assertEquals(PlayMode.Single, modeForShuffle(false, PlayMode.Single))
        assertEquals(PlayMode.Loop, modeForShuffle(false, PlayMode.Loop))
        assertEquals(PlayMode.Order, modeForShuffle(false, PlayMode.Order))
    }

    @Test
    fun `volume and rate convert and clamp at the MPRIS bounds`() {
        assertEquals(0.5, mprisVolume(0.5f, muted = false))
        assertEquals(0.0, mprisVolume(0.8f, muted = true))
        assertEquals(1.0, mprisVolume(1.5f, muted = false))
        assertEquals(0.0, mprisVolume(-0.5f, muted = false))
        assertEquals(0.0, mprisVolume(Float.NaN, muted = false))
        assertEquals(0.42f, mprisVolumeToPlayer(0.42))
        assertEquals(0f, mprisVolumeToPlayer(-1.0))
        assertEquals(1f, mprisVolumeToPlayer(2.0))
        assertNull(mprisVolumeToPlayer(Double.NaN))

        assertEquals(1.25, mprisRate(1.25f))
        assertEquals(MPRIS_MAX_RATE, mprisRate(3f))
        assertEquals(MPRIS_MIN_RATE, mprisRate(0.1f))
        assertEquals(1.0, mprisRate(Float.NaN))
        assertEquals(1.25f, mprisRateToSpeed(1.25))
        assertEquals(MPRIS_MAX_RATE.toFloat(), mprisRateToSpeed(3.0))
        assertEquals(MPRIS_MIN_RATE.toFloat(), mprisRateToSpeed(0.1))
        assertNull(mprisRateToSpeed(Double.NaN))
    }

    @Test
    fun `position and seek conversion is clamped and overflow safe`() {
        assertEquals(1_234_000L, positionMicros(1_234L))
        assertEquals(0L, positionMicros(-5L))
        assertEquals(Long.MAX_VALUE, positionMicros(Long.MAX_VALUE))
        assertEquals(200_000_000L, durationMicros(200_000L))
        assertEquals(1_234L, microsToMillis(1_234_999L))

        assertEquals(5_000_000L, seekTargetMicros(3_000_000L, 2_000_000L, 10_000_000L))
        assertEquals(1_000_000L, seekTargetMicros(3_000_000L, -2_000_000L, 10_000_000L))
        assertEquals(10_000_000L, seekTargetMicros(9_000_000L, 2_000_000L, 10_000_000L))
        assertEquals(0L, seekTargetMicros(1_000_000L, -5_000_000L, 10_000_000L))
        assertEquals(0L, seekTargetMicros(1_000_000L, 1_000_000L, 0L))
        assertEquals(Long.MAX_VALUE, seekTargetMicros(Long.MAX_VALUE - 1L, 5L, Long.MAX_VALUE))
        assertEquals(0L, seekTargetMicros(0L, Long.MIN_VALUE, 10L))

        assertEquals(5_000_000L, setPositionTargetMicros(5_000_000L, 10_000_000L))
        assertEquals(0L, setPositionTargetMicros(0L, 10_000_000L))
        assertNull(setPositionTargetMicros(-1L, 10_000_000L))
        assertNull(setPositionTargetMicros(10_000_001L, 10_000_000L))
        assertNull(setPositionTargetMicros(1L, 0L))
    }

    @Test
    fun `player property map reports every required property with its D-Bus signature`() {
        val playing = state(
            track = song(),
            durationMs = 200_000L,
            positionMs = 1_000L,
            playing = true,
            active = true,
            volume = 0.5f,
            speed = 1.25f,
            mode = PlayMode.Loop,
            queueSize = 3,
        )
        val properties = playing.toProperties()
        assertEquals("Playing", properties.playbackStatus)
        assertEquals("Playlist", properties.loopStatus)
        assertFalse(properties.shuffle)
        assertEquals(0.5, properties.volume)
        assertEquals(1.25, properties.rate)
        assertTrue(properties.canGoNext)
        assertTrue(properties.canGoPrevious)
        assertTrue(properties.canPlay)
        assertTrue(properties.canPause)
        assertTrue(properties.canSeek)
        assertTrue(properties.canControl)

        val map = playing.toDbusProperties()
        assertEquals(
            setOf(
                "PlaybackStatus", "LoopStatus", "Rate", "Shuffle", "Metadata", "Volume", "Position",
                "MinimumRate", "MaximumRate", "CanGoNext", "CanGoPrevious", "CanPlay", "CanPause",
                "CanSeek", "CanControl",
            ),
            map.keys,
        )
        assertEquals("s", map.getValue("PlaybackStatus").sig)
        assertEquals("d", map.getValue("Volume").sig)
        assertEquals("a{sv}", map.getValue("Metadata").sig)
        assertEquals("x", map.getValue("Position").sig)
        assertEquals(1_000_000L, map.getValue("Position").value)
        assertEquals("d", map.getValue("MinimumRate").sig)
        assertEquals(0.5, map.getValue("MinimumRate").value)
        assertEquals(2.0, map.getValue("MaximumRate").value)
        assertEquals("b", map.getValue("CanControl").sig)

        val metadata = map.getValue("Metadata").value as Map<*, *>
        val trackId = metadata["mpris:trackid"] as org.freedesktop.dbus.types.Variant<*>
        assertEquals("/org/mpris/MediaPlayer2/Track/123", (trackId.value as DBusPath).path)
        assertTrue(metadata.containsKey("xesam:title"))
    }

    @Test
    fun `idle state is stopped and cannot pause seek or skip`() {
        val properties = EMPTY_MPRIS_STATE.toProperties()
        assertEquals("Stopped", properties.playbackStatus)
        assertEquals("None", properties.loopStatus)
        assertFalse(properties.shuffle)
        assertEquals(0.0, properties.volume)
        assertEquals(1.0, properties.rate)
        assertFalse(properties.canGoNext)
        assertFalse(properties.canGoPrevious)
        assertTrue(properties.canPlay)
        assertFalse(properties.canPause)
        assertFalse(properties.canSeek)
        assertTrue(properties.canControl)
        assertEquals(MPRIS_NO_TRACK, properties.metadata.trackId)
    }

    @Test
    fun `changed properties contain only real differences`() {
        val base = state(
            track = song(),
            durationMs = 200_000L,
            positionMs = 1_000L,
            playing = true,
            active = true,
            volume = 0.5f,
            mode = PlayMode.Loop,
            queueSize = 3,
        )
        val baseline = base.toProperties()

        // Position ticks and array-valued metadata are rebuilt every frame; they must not signal.
        assertTrue(base.copy(positionMs = 2_000L).toProperties().changedFrom(baseline).isEmpty())

        val louder = base.copy(volume = 0.9f).toProperties().changedFrom(baseline)
        assertEquals(setOf("Volume"), louder.keys)
        assertEquals(0.9f.toDouble(), louder.getValue("Volume").value)

        val muted = base.copy(muted = true).toProperties().changedFrom(baseline)
        assertEquals(setOf("Volume"), muted.keys)
        assertEquals(0.0, muted.getValue("Volume").value)

        val single = base.copy(mode = PlayMode.Single).toProperties().changedFrom(baseline)
        assertEquals(setOf("LoopStatus"), single.keys)
        assertEquals("Track", single.getValue("LoopStatus").value)

        val random = base.copy(mode = PlayMode.Shuffle).toProperties().changedFrom(baseline)
        assertEquals(setOf("LoopStatus", "Shuffle"), random.keys)

        val nextTrack = base.copy(track = song(id = 124L)).toProperties().changedFrom(baseline)
        assertEquals(setOf("Metadata"), nextTrack.keys)
        val metadata = nextTrack.getValue("Metadata")
        assertEquals("a{sv}", metadata.sig)

        val paused = base.copy(playing = false).toProperties().changedFrom(baseline)
        assertEquals(setOf("PlaybackStatus"), paused.keys)
        assertEquals("Paused", paused.getValue("PlaybackStatus").value)

        val finished = base.copy(playing = false, active = false).toProperties().changedFrom(baseline)
        assertEquals(setOf("PlaybackStatus", "CanPause", "CanSeek"), finished.keys)
    }

    @Test
    fun `root interface properties match the requested contract`() {
        assertEquals(APP_DISPLAY_NAME, MPRIS_ROOT_PROPERTIES.getValue("Identity").value)
        assertEquals(APP_ID, MPRIS_ROOT_PROPERTIES.getValue("DesktopEntry").value)
        assertEquals(false, MPRIS_ROOT_PROPERTIES.getValue("CanQuit").value)
        assertEquals(true, MPRIS_ROOT_PROPERTIES.getValue("CanRaise").value)
        assertEquals(false, MPRIS_ROOT_PROPERTIES.getValue("HasTrackList").value)
        for (name in listOf("SupportedUriSchemes", "SupportedMimeTypes")) {
            val value = MPRIS_ROOT_PROPERTIES.getValue(name)
            assertEquals("as", value.sig)
            assertTrue((value.value as Array<*>).isEmpty())
        }
    }
}
