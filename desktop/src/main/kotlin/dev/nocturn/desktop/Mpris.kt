package dev.nocturn.desktop

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.types.Variant

internal const val MPRIS_BUS_NAME = "org.mpris.MediaPlayer2.Nocturn"
internal const val MPRIS_OBJECT_PATH = "/org/mpris/MediaPlayer2"
internal const val MPRIS_ROOT_INTERFACE = "org.mpris.MediaPlayer2"
internal const val MPRIS_PLAYER_INTERFACE = "org.mpris.MediaPlayer2.Player"
internal const val MPRIS_NO_TRACK = "/org/mpris/MediaPlayer2/TrackList/NoTrack"
internal const val MPRIS_TRACK_PREFIX = "/org/mpris/MediaPlayer2/Track"
internal const val MPRIS_MIN_RATE = 0.5
internal const val MPRIS_MAX_RATE = 2.0

/** MPRIS is a Linux desktop protocol; Windows and other hosts treat the bridge as absent. */
internal fun isLinuxPlatform(osName: String = System.getProperty("os.name").orEmpty()): Boolean =
    osName.contains("Linux", ignoreCase = true)

/**
 * Everything the MPRIS properties need from [DesktopPlayer], sampled as a value so the Compose
 * bridge can observe changes and the D-Bus threads can read a coherent, cached snapshot.
 */
internal data class MprisState(
    val track: Track?,
    val durationMs: Long,
    val positionMs: Long,
    val playing: Boolean,
    val loading: Boolean,
    val active: Boolean,
    val volume: Float,
    val muted: Boolean,
    val speed: Float,
    val mode: PlayMode,
    val queueSize: Int,
) {
    fun hasTrack(): Boolean = track != null
}

internal val EMPTY_MPRIS_STATE = MprisState(
    track = null,
    durationMs = 0L,
    positionMs = 0L,
    playing = false,
    loading = false,
    active = false,
    volume = 0f,
    muted = false,
    speed = 1f,
    mode = PlayMode.Order,
    queueSize = 0,
)

internal fun DesktopPlayer.mprisState(): MprisState = MprisState(
    track = current,
    durationMs = durationMs,
    positionMs = positionMs,
    playing = playing,
    loading = loading,
    active = active,
    volume = volume,
    muted = muted,
    speed = speed,
    mode = mode,
    queueSize = queue.size,
)

/**
 * MPRIS has three playback states. The player has no explicit stopped mode: once audio started,
 * pausing keeps `active` set; a finished queue or a failed load leaves a current track behind with
 * `active` cleared, which is reported as Stopped.
 */
internal fun playbackStatus(hasTrack: Boolean, playing: Boolean, loading: Boolean, active: Boolean): String = when {
    !hasTrack -> "Stopped"
    playing || loading -> "Playing"
    active -> "Paused"
    else -> "Stopped"
}

internal fun loopStatus(mode: PlayMode): String = when (mode) {
    PlayMode.Single -> "Track"
    PlayMode.Loop -> "Playlist"
    PlayMode.Order, PlayMode.Shuffle -> "None"
}

internal fun shuffleEnabled(mode: PlayMode): Boolean = mode == PlayMode.Shuffle

/** Returns null for an unknown MPRIS LoopStatus value. */
internal fun modeForLoopStatus(status: String, current: PlayMode): PlayMode? = when (status) {
    "Track" -> PlayMode.Single
    "Playlist" -> PlayMode.Loop
    "None" -> if (current == PlayMode.Shuffle) PlayMode.Shuffle else PlayMode.Order
    else -> null
}

/** Setting Shuffle to false only leaves random playback; other repeat modes are kept. */
internal fun modeForShuffle(enabled: Boolean, current: PlayMode): PlayMode =
    if (enabled) PlayMode.Shuffle else if (current == PlayMode.Shuffle) PlayMode.Order else current

/** MPRIS Volume doubles as the mute toggle: the player's separate mute flag reads as 0.0. */
internal fun mprisVolume(volume: Float, muted: Boolean): Double =
    if (muted || volume.isNaN()) 0.0 else volume.coerceIn(0f, 1f).toDouble()

internal fun mprisVolumeToPlayer(value: Double): Float? =
    if (value.isNaN()) null else value.coerceIn(0.0, 1.0).toFloat()

internal fun mprisRate(speed: Float): Double =
    if (speed.isNaN()) 1.0 else speed.coerceIn(MPRIS_MIN_RATE.toFloat(), MPRIS_MAX_RATE.toFloat()).toDouble()

internal fun mprisRateToSpeed(rate: Double): Float? =
    if (rate.isNaN()) null else rate.coerceIn(MPRIS_MIN_RATE, MPRIS_MAX_RATE).toFloat()

private fun millisToMicros(millis: Long): Long {
    if (millis <= 0L) return 0L
    return if (millis > Long.MAX_VALUE / 1_000L) Long.MAX_VALUE else millis * 1_000L
}

/** Position/length conversion, clamped at zero and saturated on overflow. */
internal fun positionMicros(positionMs: Long): Long = millisToMicros(positionMs)

internal fun durationMicros(durationMs: Long): Long = millisToMicros(durationMs)

internal fun microsToMillis(micros: Long): Long = micros / 1_000L

/**
 * Clamps a relative seek to the track. MPRIS Seek offsets are microseconds and can be negative.
 * A zero-length track is treated as position 0.
 */
internal fun seekTargetMicros(positionUs: Long, offsetUs: Long, durationUs: Long): Long {
    val start = positionUs.coerceAtLeast(0L)
    val moved = when {
        offsetUs > 0L && start > Long.MAX_VALUE - offsetUs -> Long.MAX_VALUE
        offsetUs < 0L && start < Long.MIN_VALUE - offsetUs -> Long.MIN_VALUE
        else -> start + offsetUs
    }
    return moved.coerceIn(0L, durationUs.coerceAtLeast(0L))
}

/** MPRIS SetPosition ignores out-of-range positions and calls with no seekable length. */
internal fun setPositionTargetMicros(positionUs: Long, durationUs: Long): Long? =
    if (durationUs <= 0L || positionUs < 0L || positionUs > durationUs) null else positionUs

/**
 * Encodes an arbitrary track key as a single D-Bus object path element. Only [A-Za-z0-9] is kept,
 * every UTF-8 byte (including `_`, `/`, spaces and non-ASCII characters) becomes `_` plus two
 * lowercase hex digits, so distinct keys never share a track id.
 */
internal fun escapeTrackId(key: String): String {
    if (key.isEmpty()) return "_"
    val hex = "0123456789abcdef"
    return buildString(key.length) {
        for (byte in key.toByteArray(Charsets.UTF_8)) {
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9') {
                append(char)
            } else {
                append('_').append(hex[value ushr 4]).append(hex[value and 0x0F])
            }
        }
    }
}

internal fun trackObjectPath(track: Track?): String =
    if (track == null) MPRIS_NO_TRACK else "$MPRIS_TRACK_PREFIX/${escapeTrackId(track.key)}"

/** The immutable metadata model; converted to `a{sv}` only when D-Bus asks for it. */
internal data class MprisMetadata(
    val trackId: String,
    val lengthUs: Long,
    val title: String?,
    val artists: List<String>,
    val album: String?,
    val artUrl: String?,
) {
    fun toDbusMap(): Map<String, Variant<*>> {
        val properties = LinkedHashMap<String, Variant<*>>()
        properties["mpris:trackid"] = Variant<Any>(DBusPath(trackId), "o")
        if (title != null) {
            properties["mpris:length"] = Variant<Any>(lengthUs, "x")
            properties["xesam:title"] = Variant<Any>(title, "s")
            properties["xesam:artist"] = Variant<Any>(artists.toTypedArray(), "as")
            if (album != null) properties["xesam:album"] = Variant<Any>(album, "s")
            if (artUrl != null) properties["mpris:artUrl"] = Variant<Any>(artUrl, "s")
        }
        return properties
    }
}

internal fun mprisMetadata(track: Track?, durationMs: Long): MprisMetadata {
    if (track == null) {
        return MprisMetadata(
            trackId = MPRIS_NO_TRACK,
            lengthUs = 0L,
            title = null,
            artists = emptyList(),
            album = null,
            artUrl = null,
        )
    }
    val effectiveDurationMs = if (durationMs > 0L) durationMs else track.durationMs
    return MprisMetadata(
        trackId = trackObjectPath(track),
        lengthUs = durationMicros(effectiveDurationMs),
        title = track.title,
        artists = listOf(track.artist),
        album = track.album.takeIf { it.isNotBlank() },
        artUrl = track.cover?.takeIf { it.isNotBlank() },
    )
}

/** Player properties that can change while the app runs; Position is handled separately. */
internal data class MprisProperties(
    val playbackStatus: String,
    val loopStatus: String,
    val shuffle: Boolean,
    val metadata: MprisMetadata,
    val volume: Double,
    val rate: Double,
    val canGoNext: Boolean,
    val canGoPrevious: Boolean,
    val canPlay: Boolean,
    val canPause: Boolean,
    val canSeek: Boolean,
    val canControl: Boolean,
) {
    fun asDbusMap(positionUs: Long): Map<String, Variant<*>> = linkedMapOf(
        "PlaybackStatus" to Variant<Any>(playbackStatus, "s"),
        "LoopStatus" to Variant<Any>(loopStatus, "s"),
        "Rate" to Variant<Any>(rate, "d"),
        "Shuffle" to Variant<Any>(shuffle, "b"),
        "Metadata" to Variant<Any>(metadata.toDbusMap(), "a{sv}"),
        "Volume" to Variant<Any>(volume, "d"),
        "Position" to Variant<Any>(positionUs, "x"),
        "MinimumRate" to Variant<Any>(MPRIS_MIN_RATE, "d"),
        "MaximumRate" to Variant<Any>(MPRIS_MAX_RATE, "d"),
        "CanGoNext" to Variant<Any>(canGoNext, "b"),
        "CanGoPrevious" to Variant<Any>(canGoPrevious, "b"),
        "CanPlay" to Variant<Any>(canPlay, "b"),
        "CanPause" to Variant<Any>(canPause, "b"),
        "CanSeek" to Variant<Any>(canSeek, "b"),
        "CanControl" to Variant<Any>(canControl, "b"),
    )

    /** PropertiesChanged carries only what actually changed. Position never triggers a signal. */
    fun changedFrom(previous: MprisProperties): Map<String, Variant<*>> {
        val changed = LinkedHashMap<String, Variant<*>>()
        if (previous.playbackStatus != playbackStatus) {
            changed["PlaybackStatus"] = Variant<Any>(playbackStatus, "s")
        }
        if (previous.loopStatus != loopStatus) {
            changed["LoopStatus"] = Variant<Any>(loopStatus, "s")
        }
        if (previous.shuffle != shuffle) {
            changed["Shuffle"] = Variant<Any>(shuffle, "b")
        }
        if (previous.metadata != metadata) {
            changed["Metadata"] = Variant<Any>(metadata.toDbusMap(), "a{sv}")
        }
        if (previous.volume != volume) {
            changed["Volume"] = Variant<Any>(volume, "d")
        }
        if (previous.rate != rate) {
            changed["Rate"] = Variant<Any>(rate, "d")
        }
        if (previous.canGoNext != canGoNext) {
            changed["CanGoNext"] = Variant<Any>(canGoNext, "b")
        }
        if (previous.canGoPrevious != canGoPrevious) {
            changed["CanGoPrevious"] = Variant<Any>(canGoPrevious, "b")
        }
        if (previous.canPlay != canPlay) {
            changed["CanPlay"] = Variant<Any>(canPlay, "b")
        }
        if (previous.canPause != canPause) {
            changed["CanPause"] = Variant<Any>(canPause, "b")
        }
        if (previous.canSeek != canSeek) {
            changed["CanSeek"] = Variant<Any>(canSeek, "b")
        }
        if (previous.canControl != canControl) {
            changed["CanControl"] = Variant<Any>(canControl, "b")
        }
        return changed
    }
}

internal fun MprisState.toProperties(): MprisProperties {
    val hasTrack = hasTrack()
    return MprisProperties(
        playbackStatus = playbackStatus(hasTrack, playing, loading, active),
        loopStatus = loopStatus(mode),
        shuffle = shuffleEnabled(mode),
        metadata = mprisMetadata(track, durationMs),
        volume = mprisVolume(volume, muted),
        rate = mprisRate(speed),
        canGoNext = queueSize > 0,
        canGoPrevious = queueSize > 0,
        canPlay = true,
        canPause = hasTrack && active,
        canSeek = hasTrack && active && durationMs > 0L,
        canControl = true,
    )
}

/** Full Player property map including the on-demand Position property. */
internal fun MprisState.toDbusProperties(): Map<String, Variant<*>> =
    toProperties().asDbusMap(positionMicros(positionMs))
