package dev.nocturn.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.nocturn.app.data.model.Lyrics
import dev.nocturn.app.data.toPlayerLyrics
import dev.nocturn.localapi.client.AudioQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import kotlin.math.roundToInt

internal fun steppedVolume(current: Float, steps: Int): Float =
    (((current.coerceIn(0f, 1f) * 100f).roundToInt() + steps).coerceIn(0, 100)) / 100f

internal enum class PlayMode(val label: String) {
    Order("顺序播放"), Loop("列表循环"), Single("单曲循环"), Shuffle("随机播放"),
}

internal class DesktopPlayer(
    private val scope: CoroutineScope,
    private val music: Music,
    private val notify: (String) -> Unit,
    private val audioCache: AudioCache? = null,
    private val initialTracks: () -> List<Track>,
) : AutoCloseable {
    var onPlayRequest: () -> Unit = {}
    var onPlayed: (Track) -> Unit = {}
    var mode by mutableStateOf(PlayMode.Order)
    private var pendingNext: Track? = null
    private val audio = DesktopAudio()
    private var playback: Job? = null
    private var lyricsJob: Job? = null
    private var prefetchJob: Job? = null
    private var loadingWatchdog: Job? = null
    var active by mutableStateOf(false)
        private set
    var resumable by mutableStateOf(false)
        private set
    var queue by mutableStateOf(emptyList<Track>())
        private set
    var current by mutableStateOf<Track?>(null)
        private set
    var lyrics by mutableStateOf<Lyrics?>(null)
        private set
    var lyricsFailed by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var trial by mutableStateOf(false)
        private set
    var progress by mutableStateOf(AudioProgress(0, 0, false))
        private set
    val playing by androidx.compose.runtime.derivedStateOf { progress.playing }
    val positionMs get() = progress.positionMs
    val durationMs get() = progress.durationMs
    private var level by mutableStateOf(0.65f)
    val volume get() = level
    var muted by mutableStateOf(false)
        private set

    var showTranslation by mutableStateOf(true)
    var showRomanization by mutableStateOf(false)
    var quality by mutableStateOf(AudioQuality.Standard)
    var speed by mutableStateOf(1f)
        private set
    var stopAtEnd by mutableStateOf(false)
        private set
    var sleepMinutes by mutableStateOf(0)
        private set
    var sleepSeconds by mutableStateOf(0)
        private set
    private var timer: Job? = null
    private var resumePositionMs = 0L
    private var pendingSeekMs = 0L
    private var pendingPlayRequest = false
    private val shuffle = ShuffleState()
    private var shuffleActive = false

    fun setPlaybackSpeed(value: Float) {
        require(value in 0.5f..2f)
        speed = value
        audio.setSpeed(value)
    }

    fun cancelSleep() {
        timer?.cancel()
        timer = null
        stopAtEnd = false
        sleepMinutes = 0
        sleepSeconds = 0
    }

    fun sleepAfterSong() {
        cancelSleep()
        stopAtEnd = true
    }

    fun sleepIn(minutes: Int) {
        require(minutes in 1..90)
        cancelSleep()
        sleepMinutes = minutes
        sleepSeconds = minutes * 60
        val deadline = System.nanoTime() + sleepSeconds * 1_000_000_000L
        timer = scope.launch {
            while (sleepSeconds > 0) {
                delay(1000)
                sleepSeconds = ((deadline - System.nanoTime() + 999_999_999L) / 1_000_000_000L)
                    .coerceAtLeast(0L).toInt()
            }
            sleepMinutes = 0
            if (loading) {
                playback?.cancel()
                audio.stop()
                active = false
                resumable = false
                loading = false
            } else if (active) audio.pause()
            notify("定时结束，已停止播放")
        }
    }

    fun setVolume(value: Float) {
        level = value.coerceIn(0f, 1f)
        muted = level == 0f
        audio.setVolume(level)
    }

    fun toggleMute() {
        muted = !muted
        if (!muted && level == 0f) level = 0.65f
        audio.setVolume(if (muted) 0f else level)
    }

    fun toggle() {
        when {
            loading -> return
            current == null -> {
                val tracks = initialTracks()
                if (tracks.isEmpty()) {
                    pendingPlayRequest = true
                    notify("请先选择歌曲或打开音频文件")
                } else {
                    pendingPlayRequest = false
                    play(tracks.first(), tracks)
                }
            }
            !active -> {
                pendingPlayRequest = false
                play(requireNotNull(current), queue)
            }
            playing -> audio.pause()
            else -> {
                pendingPlayRequest = false
                audio.resume()
            }
        }
    }

    fun play() {
        when {
            loading -> Unit
            current == null -> {
                val tracks = initialTracks()
                if (tracks.isEmpty()) {
                    pendingPlayRequest = true
                    notify("请先选择歌曲或打开音频文件")
                } else {
                    pendingPlayRequest = false
                    play(tracks.first(), tracks)
                }
            }
            !active -> {
                pendingPlayRequest = false
                play(requireNotNull(current), queue)
            }
            !playing -> {
                pendingPlayRequest = false
                audio.resume()
            }
        }
    }

    fun pause() {
        if (active && playing) audio.pause()
    }

    /** Snapshot persisted between launches. */
    fun playbackSnapshot(): PlaybackState = PlaybackState(
        queue = queue,
        current = current,
        positionMs = if (current == null) 0L else progress.positionMs.coerceAtLeast(0L),
        volume = volume,
        muted = muted,
        speed = speed,
        mode = mode,
    )

    /** Restores the last queue, track and settings, always leaving playback paused. */
    fun restorePlayback(state: PlaybackState) {
        playback?.cancel()
        playback = null
        prefetchJob?.cancel()
        prefetchJob = null
        loadingWatchdog?.cancel()
        loadingWatchdog = null
        lyricsJob?.cancel()
        lyricsJob = null
        audio.stop()
        pendingNext = null
        active = false
        resumable = false
        loading = false
        trial = false
        lyrics = null
        lyricsFailed = false
        pendingSeekMs = 0L
        level = state.volume.coerceIn(0f, 1f)
        muted = state.muted
        speed = state.speed.coerceIn(0.5f, 2f)
        mode = state.mode
        val restoredQueue = state.queue
        val restoredTrack = state.current ?: restoredQueue.firstOrNull()
        queue = restoredQueue
        current = restoredTrack
        val duration = restoredTrack?.durationMs?.takeIf { it > 0L } ?: Long.MAX_VALUE
        resumePositionMs = state.positionMs.coerceIn(0L, duration)
        progress = AudioProgress(resumePositionMs, restoredTrack?.durationMs ?: 0L, false)
        resumable = restoredTrack != null
        audio.setVolume(if (muted) 0f else level)
        if (restoredTrack != null) lyricsJob = loadLyrics(restoredTrack)
        shuffle.reset()
        shuffleActive = false
        if (pendingPlayRequest) {
            pendingPlayRequest = false
            if (restoredTrack != null) play(restoredTrack, restoredQueue)
        }
    }

    /** One mouse-wheel notch equals one volume percentage point. */
    fun adjustVolume(steps: Int) {
        setVolume(steppedVolume(if (muted) 0f else volume, steps))
    }

    fun seek(ms: Long) {
        if (active) audio.seek(ms.coerceIn(0, durationMs))
    }

    fun previous() = advance(-1)
    fun next() = advance(1)

    private fun advance(step: Int, ended: Boolean = false) {
        if (queue.isEmpty()) return
        syncShuffleMode()
        if (mode == PlayMode.Shuffle) {
            if (step > 0) {
                if (pendingNext != null) {
                    val next = requireNotNull(pendingNext)
                    shuffle.remember(current)
                    shuffle.discard(next)
                    play(next, queue, preserveShuffle = true)
                } else {
                    shuffle.remember(current)
                    val next = shuffle.next(queue, current) ?: return
                    play(next, queue, preserveShuffle = true)
                }
            } else {
                val next = shuffle.previous(queue) ?: return
                play(next, queue, preserveShuffle = true)
            }
            return
        }
        val index = queue.indexOf(current)
        val next = when {
            step > 0 && pendingNext != null -> requireNotNull(pendingNext)
            ended && mode == PlayMode.Single -> queue[index]
            ended && mode == PlayMode.Order && index == queue.lastIndex -> return
            else -> queue[(index + step).mod(queue.size)]
        }
        play(next, queue)
    }

    private fun syncShuffleMode() {
        if (mode == PlayMode.Shuffle) {
            if (!shuffleActive) {
                shuffleActive = true
                shuffle.reset()
            }
        } else if (shuffleActive) {
            shuffleActive = false
            shuffle.reset()
        }
    }

    fun enqueue(track: Track, next: Boolean = false) {
        if (track.key == current?.key) {
            notify("正在播放这首歌")
            return
        }
        if (current == null) {
            play(track, listOf(track))
            return
        }
        val updated = queue.filterNot { it.key == track.key }.toMutableList()
        updated.add(if (next) updated.indexOf(current) + 1 else updated.size, track)
        queue = updated
        if (next) pendingNext = track else if (pendingNext == track) pendingNext = null
        notify(if (next) "已设为下一首" else "已加入队列末尾")
    }

    fun remove(track: Track) {
        val index = queue.indexOf(track)
        if (index == -1) return
        if (track == pendingNext) pendingNext = null
        queue = queue - track
        if (track != current) return
        if (queue.isNotEmpty()) {
            play(queue[index.mod(queue.size)], queue)
        } else {
            playback?.cancel()
            lyricsJob?.cancel()
            lyricsJob = null
            prefetchJob?.cancel()
            prefetchJob = null
            loadingWatchdog?.cancel()
            loadingWatchdog = null
            audio.stop()
            cancelSleep()
            current = null
            progress = AudioProgress(0, 0, false)
            active = false
            resumable = false
            loading = false
            lyrics = null
            lyricsFailed = false
        }
    }

    /** Extend a still-unmodified queue when an auto-paged list appends its next page. */
    fun extendQueueIfPrefix(previous: List<Track>, updated: List<Track>) {
        if (previous.isNotEmpty() && queue == previous && updated.size > previous.size) {
            queue = updated
        }
    }

    fun play(
        track: Track,
        tracks: List<Track>,
        preserveShuffle: Boolean = false,
        requestedQuality: AudioQuality = quality,
    ) {
        pendingPlayRequest = false
        syncShuffleMode()
        if (!preserveShuffle || mode != PlayMode.Shuffle) shuffle.reset()
        val startAt = if (track.key == current?.key) {
            val duration = track.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
            resumePositionMs.coerceIn(0L, duration)
        } else {
            0L
        }
        resumePositionMs = 0L
        onPlayRequest()
        playback?.cancel()
        lyricsJob?.cancel()
        lyricsJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        loadingWatchdog?.cancel()
        loadingWatchdog = null
        audio.stop()
        active = false
        resumable = false
        pendingSeekMs = startAt
        progress = AudioProgress(startAt, track.durationMs, false)
        loading = true
        resumable = false
        trial = false
        pendingNext = null
        current = track
        queue = tracks
        lyrics = null
        lyricsFailed = false

        fun failed(message: String) {
            loadingWatchdog?.cancel()
            loadingWatchdog = null
            loading = false
            active = false
            resumable = false
            pendingSeekMs = 0L
            progress = progress.copy(playing = false)
            notify(message)
        }

        playback = scope.launch {
            launch {
                val loaded = try {
                    music.lyrics(track).toPlayerLyrics().also { ensureActive() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    ensureActive()
                    null
                }
                if (current?.key == track.key) {
                    lyrics = loaded ?: Lyrics.EMPTY
                    lyricsFailed = loaded == null
                }
            }
            val source = try {
                music.source(track, requestedQuality)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ensureActive()
                failed("无法获取音频，请检查网络并重试")
                return@launch
            }
            ensureActive()
            if (source == null) {
                failed("这首歌暂时无法播放，请试试其他歌曲")
                return@launch
            }
            trial = source.trial
            var playbackFile: File? = null
            var temporary: java.nio.file.Path? = null
            if (source.uri.scheme == "https") {
                val cached = audioCache?.lookup(track, source.trial, source.uri, requestedQuality)
                if (cached != null) {
                    playbackFile = cached
                } else {
                    val suffix = audioFileSuffix(source.uri)
                    val file = try {
                        Files.createTempFile("nocturn-audio-${ProcessHandle.current().pid()}-", suffix)
                    } catch (_: java.io.IOException) {
                        failed("无法写入音频缓存，请检查目录权限和可用空间")
                        return@launch
                    }
                    try {
                        preparePlaybackFile(source.uri, file)
                        ensureActive()
                        val stored = audioCache?.store(track, source.trial, source.uri, file.toFile(), requestedQuality)
                        if (stored != null) {
                            playbackFile = stored
                        } else {
                            playbackFile = file.toFile()
                            temporary = file
                        }
                    } catch (failure: Exception) {
                        if (!file.toFile().delete()) file.toFile().deleteOnExit()
                        if (failure is CancellationException) throw failure
                        ensureActive()
                        failed("无法加载音频，请检查网络和可用空间后重试")
                        return@launch
                    }
                }
            }
            audio.play(
                playbackFile?.toURI() ?: source.uri, if (muted) 0f else volume,
                temporaryFile = temporary,
                speed = speed,
                onUpdate = {
                    if (it.playing && !active) {
                        loadingWatchdog?.cancel()
                        loadingWatchdog = null
                        active = true
                        onPlayed(track)
                        prefetchNext()
                        if (pendingSeekMs > 0L) {
                            val target = pendingSeekMs
                            pendingSeekMs = 0L
                            audio.seek(target)
                            loading = false
                            progress = it.copy(positionMs = target)
                        } else {
                            loading = false
                            progress = it
                        }
                    } else {
                        loading = !active
                        progress = it
                    }
                },
                onEnd = {
                    active = false
                    resumable = false
                    loading = false
                    progress = progress.copy(positionMs = durationMs, playing = false)
                    if (stopAtEnd) {
                        cancelSleep()
                        notify("本首已播完，已停止播放")
                    } else advance(1, ended = true)
                },
                onError = {
                    val fallback = fallbackQuality(requestedQuality)
                    if (fallback != null && current?.key == track.key) {
                        notify("${requestedQuality.displayName()}播放失败，已切换为${fallback.displayName()}音质")
                        scope.launch {
                            play(track, tracks, preserveShuffle = true, requestedQuality = fallback)
                        }
                    } else {
                        failed("播放失败，请检查音源和音频设备后重试")
                    }
                },
            )
        }
        if (loading) {
            loadingWatchdog = scope.launch {
                delay(60_000)
                if (loading && current?.key == track.key) {
                    playback?.cancel()
                    audio.stop()
                    failed("加载音频超时，请检查网络后重试")
                }
            }
        }
    }

    override fun close() {
        cancelSleep()
        playback?.cancel()
        lyricsJob?.cancel()
        prefetchJob?.cancel()
        loadingWatchdog?.cancel()
        audio.close()
    }

    private fun prefetchNext() {
        val cache = audioCache ?: return
        val track = nextTrackForPrefetch() ?: return
        if (track.file != null || track.id == null || track.id <= 0L) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            try {
                val source = music.source(track, quality) ?: return@launch
                if (source.uri.scheme != "https") return@launch
                if (cache.lookup(track, source.trial, source.uri, quality) != null) return@launch
                val suffix = audioFileSuffix(source.uri)
                val file = try {
                    Files.createTempFile("nocturn-prefetch-${ProcessHandle.current().pid()}-", suffix)
                } catch (_: java.io.IOException) {
                    return@launch
                }
                try {
                    preparePlaybackFile(source.uri, file)
                    ensureActive()
                    withContext(Dispatchers.IO) {
                        cache.store(track, source.trial, source.uri, file.toFile(), quality)
                    }
                } finally {
                    if (file.toFile().exists()) file.toFile().delete()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Prefetch is best-effort; the normal load path still runs on advance.
            }
        }
    }

    private fun nextTrackForPrefetch(): Track? {
        if (queue.isEmpty()) return null
        val index = queue.indexOf(current)
        if (index < 0) return null
        return when {
            pendingNext != null -> pendingNext
            mode == PlayMode.Single || mode == PlayMode.Shuffle -> null
            mode == PlayMode.Order && index == queue.lastIndex -> null
            else -> queue[(index + 1).mod(queue.size)]
        }
    }

    private fun fallbackQuality(quality: AudioQuality): AudioQuality? = when (quality) {
        AudioQuality.Sky, AudioQuality.Jymaster, AudioQuality.Vivid, AudioQuality.Dolby,
        AudioQuality.Jyeffect, AudioQuality.Hires, AudioQuality.Lossless -> AudioQuality.Exhigh
        AudioQuality.Exhigh, AudioQuality.Higher -> AudioQuality.Standard
        AudioQuality.Standard -> null
    }

    private fun loadLyrics(track: Track): Job = scope.launch {
        val loaded = try {
            music.lyrics(track).toPlayerLyrics()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (current?.key == track.key) {
            lyrics = loaded ?: Lyrics.EMPTY
            lyricsFailed = loaded == null
        }
    }

    fun reloadLyrics() {
        val track = current ?: return
        lyricsJob?.cancel()
        lyricsJob = loadLyrics(track)
    }
}
