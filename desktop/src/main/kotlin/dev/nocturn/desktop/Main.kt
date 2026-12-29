@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.desktop

import androidx.compose.animation.*
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import dev.nocturn.app.data.model.FreeListenRights
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.ui.theme.*
import dev.nocturn.app.ui.util.LocalAnimationsEnabled
import dev.nocturn.localapi.client.LocalApiException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.awt.GraphicsEnvironment
import okio.Path.Companion.toOkioPath

fun main() {
    installShutdownWatchdog()
    applyRendererPreference()
    val uiScale = detectDesktopUiScale()
    application {
        val appScope = this
        val screen = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
        // Compose Desktop sends WindowState dp values to AWT as raw pixels. Scale the window
        // here, then provide the same density to the Compose content so the layout matches.
        val dimensions = initialWindowDimensions(screen.width, screen.height, uiScale)
        val state = rememberWindowState(
            width = dimensions.width.dp,
            height = dimensions.height.dp,
        )
        val shortcuts = remember { WindowShortcuts() }
        var windowVisible by remember { mutableStateOf(true) }
        val mainWindow = remember { mutableStateOf<java.awt.Window?>(null) }
        val showMainWindow: () -> Unit = {
            windowVisible = true
            javax.swing.SwingUtilities.invokeLater {
                mainWindow.value?.let { window ->
                    if (!window.isVisible) window.isVisible = true
                    (window as? Frame)?.let {
                        if (it.extendedState and Frame.ICONIFIED != 0) it.extendedState = Frame.NORMAL
                    }
                    window.toFront()
                    window.requestFocus()
                }
            }
        }
        Window(
            onCloseRequest = {
                windowVisible = false
            },
            title = APP_DISPLAY_NAME, state = state, visible = windowVisible,
            icon = painterResource("logo.png"),
            resizable = true,
            onPreviewKeyEvent = shortcuts::dispatch,
        ) {
            LaunchedEffect(window) {
                mainWindow.value = window
                AppIconResources.load()?.let { window.iconImage = it }
                window.minimumSize = Dimension(dimensions.minWidth, dimensions.minHeight)
            }
            CompositionLocalProvider(
                LocalDensity provides Density(uiScale, fontScale = 1f),
                LocalAnimationsEnabled provides !isSoftwareRendering(),
            ) {
                NocturnDesktop(window, shortcuts, appScope, showMainWindow)
            }
        }
    }
}

private fun applyRendererPreference() {
    val saved = runCatching {
        val file = java.io.File(desktopDataFolder(), "library.json")
        if (file.isFile) LibraryData.decode(file.readText()) else null
    }.getOrNull()
    val env = System.getenv("SKIKO_RENDER_API").orEmpty().trim().uppercase()
    val mode = when {
        env.startsWith("SOFTWARE") -> RENDER_MODE_SOFTWARE
        env.startsWith("OPENGL") -> RENDER_MODE_OPENGL
        saved?.renderModeExplicit == true -> saved.renderMode
        saved?.renderMode == RENDER_MODE_SOFTWARE -> RENDER_MODE_SOFTWARE
        else -> defaultRenderMode()
    }
    // JavaFX only hosts the audio/MediaPlayer bridge here. Its software pipeline works
    // without GL and avoids "no suitable pipeline" failures on headless/VMs.
    System.setProperty("prism.order", "sw")
    if (mode == RENDER_MODE_OPENGL) {
        System.setProperty("skiko.renderApi", "OPENGL")
    } else {
        System.setProperty("skiko.renderApi", "SOFTWARE")
    }
}

/** Material motion with every finite effect collapsed to an instant change. */
private object InstantMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

// A window can receive shortcuts even after the search field has relinquished focus.
private class WindowShortcuts {
    var handler: (KeyEvent) -> Boolean = { false }

    fun dispatch(event: KeyEvent): Boolean = handler(event)
}


internal enum class Destination(val label: String, val icon: ImageVector) {
    Home("首页", Icons.Outlined.Home),
    Search("搜索", Icons.Outlined.Search),
    Mine("我的", Icons.Outlined.LibraryMusic),
    Liked("我喜欢的音乐", Icons.Outlined.FavoriteBorder),
    Recent("最近播放", Icons.Outlined.History),
    Local("本地音乐", Icons.Outlined.FolderOpen),
    Queue("播放队列", Icons.AutoMirrored.Outlined.QueueMusic),
    Settings("设置", Icons.Outlined.Settings),
}

internal data class TrackPage(
    val tracks: List<Track>,
    val nextOffset: Int?,
)

internal class SongPage {
    var tracks by mutableStateOf(emptyList<Track>())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var request: Job? = null

    fun clear() {
        request?.cancel()
        tracks = emptyList()
        loading = false
        error = null
    }

    fun remove(predicate: (Track) -> Boolean) {
        tracks = tracks.filterNot(predicate)
    }

    fun load(scope: CoroutineScope, fetch: suspend () -> List<Track>) {
        request?.cancel()
        loading = true
        error = null
        request = scope.launch {
            try {
                val items = fetch()
                ensureActive()
                tracks = items
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ensureActive()
                error = when {
                    failure is LocalApiException && failure.code.startsWith("UPSTREAM") -> "音乐服务暂时不可用，请检查网络后重试"
                    failure is ServiceStorageException -> "本地音乐服务无法写入数据，请将 Nocturn 解压到可写目录后重试"
                    failure is IllegalStateException -> "无法连接本地音乐服务，仍可打开本地文件"
                    else -> "歌曲加载失败，请稍后重试"
                }
            } finally {
                if (isActive) loading = false
            }
        }
    }

    /**
     * Loads pages from [startOffset] in order. Each page is published immediately, so the
     * first page is visible while later pages continue in the same coroutine. [onPage] receives
     * the previous and updated lists so callers can extend an already-playing queue safely.
     */
    fun loadIncremental(
        scope: CoroutineScope,
        startOffset: Int = 0,
        fetch: suspend (Int) -> TrackPage,
        onPage: (previous: List<Track>, updated: List<Track>) -> Unit = { _, _ -> },
    ) {
        request?.cancel()
        loading = true
        error = null
        if (startOffset == 0) tracks = emptyList()
        request = scope.launch {
            var offset = startOffset
            try {
                while (isActive) {
                    val page = fetch(offset)
                    ensureActive()
                    val previous = tracks
                    val updated = if (offset == 0) page.tracks
                    else (previous + page.tracks).distinctBy { it.key }
                    tracks = updated
                    onPage(previous, updated)
                    val next = page.nextOffset
                    if (next == null || next <= offset) break
                    offset = next
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ensureActive()
                error = when {
                    failure is LocalApiException && failure.code.startsWith("UPSTREAM") -> "音乐服务暂时不可用，请检查网络后重试"
                    failure is ServiceStorageException -> "本地音乐服务无法写入数据，请将 Nocturn 解压到可写目录后重试"
                    failure is IllegalStateException -> "无法连接本地音乐服务，仍可打开本地文件"
                    else -> "歌曲加载失败，请稍后重试"
                }
            } finally {
                if (isActive) loading = false
            }
        }
    }
}


internal class DesktopState(
    val scope: CoroutineScope,
    val music: Music,
    val library: LibraryStore,
    val dataDir: String = desktopDataFolder(),
    val notify: (String) -> Unit,
) {
    init {
        music.rememberLogin = library.data.rememberLogin
    }
    val discovery = SongPage()
    val results = SongPage()
    var searchTab by mutableStateOf(SearchTab.Songs)
    var searchCollections by mutableStateOf(emptyList<SearchCollection>())
    var searchCollectionsLoading by mutableStateOf(false)
    var searchCollectionsError by mutableStateOf<String?>(null)
    var searchCollectionsOffset by mutableStateOf<Int?>(null)
    private var searchCollectionsRequest: Job? = null
    val detail = SongPage()
    val liked = SongPage()
    var likedOffset by mutableStateOf<Int?>(null)
        private set
    val lists = Destination.entries.associateWith { LazyListState() }
    val detailScroll = LazyListState()
    var selected by mutableStateOf(Destination.Home)
    var playlist by mutableStateOf<Playlist?>(null)
    var artistId by mutableStateOf<Long?>(null)
    var artistDetail by mutableStateOf<ArtistDetail?>(null)
    var artistLoading by mutableStateOf(false)
    var artistError by mutableStateOf<String?>(null)
    var artistPicker by mutableStateOf<List<ArtistRef>?>(null)
    var albumId by mutableStateOf<Long?>(null)
    var albumDetail by mutableStateOf<AlbumDetail?>(null)
    var albumLoading by mutableStateOf(false)
    var albumError by mutableStateOf<String?>(null)
    var charts by mutableStateOf(emptyList<Playlist>())
    var recommended by mutableStateOf(emptyList<Playlist>())
    var homeDaily by mutableStateOf(emptyList<Track>())
    var homePersonalized by mutableStateOf(emptyList<Track>())
    var mine by mutableStateOf(emptyList<Playlist>())
    var hot by mutableStateOf(emptyList<String>())
    var query by mutableStateOf("")
    var submitted by mutableStateOf("")
    var filter by mutableStateOf("")
    var searchOffset by mutableStateOf<Int?>(null)
    var playlistOffset by mutableStateOf<Int?>(null)
    val artistScroll = LazyListState()
    private var artistRequest: Job? = null
    val albumScroll = LazyListState()
    private var albumRequest: Job? = null
    val artistSongs = SongPage()
    var artistShowAllSongs by mutableStateOf(false)
    var artistSongsOffset by mutableStateOf<Int?>(null)
    var artistSongsTotal by mutableStateOf(0)
    var login by mutableStateOf(false)
    var lyrics by mutableStateOf(false)
    var fullPlayer by mutableStateOf(false)
    var volumeOpen by mutableStateOf(false)
    var queueOpen by mutableStateOf(false)
    var help by mutableStateOf(false)
    var openFiles: () -> Unit = {}
    var toggleMaximize: () -> Unit = {}
    var searchFocus by mutableIntStateOf(0)
    val focus = FocusRequester()
    var editing by mutableStateOf(false)
    private var shelves: Job? = null
    var loadingCard by mutableStateOf<Long?>(null)
    private var playListRequest: Job? = null
    private var queueExtensionJob: Job? = null
    private val likeRequests = mutableSetOf<Long>()
    var likedIds by mutableStateOf(emptySet<Long>())
        private set
    var showFreeListenDialog by mutableStateOf(false)
    var freeListenRights by mutableStateOf<FreeListenRights?>(null)
    var freeListenLoading by mutableStateOf(false)
        private set
    private var aboutLogoTaps = 0
    private var freeListenMonitor: Job? = null
    val audioCache = AudioCache(java.io.File(dataDir, "cache/audio")) {
        (library.data.cacheLimitMb - IMAGE_CACHE_LIMIT_MB - 8).coerceAtLeast(48).toLong() * 1024L * 1024L
    }.also { it.enforceLimit() }
    val player = DesktopPlayer(scope, music, notify, audioCache) { tracks }.apply {
        onPlayed = library::played
        onPlayRequest = { playListRequest?.cancel() }
    }

    val tracks: List<Track> get() = when {
        albumId != null -> albumTracks
        artistId != null -> if (artistShowAllSongs) artistSongs.tracks else artistTracks
        playlist != null -> detail.tracks
        selected == Destination.Home -> discovery.tracks
        selected == Destination.Search -> results.tracks
        selected == Destination.Liked -> liked.tracks
        selected == Destination.Local -> library.data.local
        selected == Destination.Queue -> player.queue
        else -> library.data.recent
    }
    val artistTracks: List<Track> get() = artistDetail?.hotSongs?.map { Track.online(it) } ?: emptyList()
    val albumTracks: List<Track> get() = albumDetail?.songs?.map { Track.online(it) } ?: emptyList()

    fun like(track: Track) {
        val id = track.id
        if (id == null || id <= 0L) {
            library.toggle(track)
            notify(if (liked(track)) "已加入本机喜欢" else "已从本机喜欢移除")
            return
        }
        if (music.profile == null) {
            notify("请登录网易云音乐账号后操作")
            return
        }
        if (!likeRequests.add(id)) return
        val target = !liked(track)
        scope.launch {
            try {
                music.setLiked(id, target)
                likedIds = if (target) likedIds + id else likedIds - id
                if (!target) liked.remove { it.id == id }
                notify(if (target) "已添加到网易云我喜欢的音乐" else "已取消喜欢")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notify("喜欢操作失败，请检查登录状态后重试")
            } finally {
                likeRequests.remove(id)
            }
        }
    }

    fun liked(track: Track): Boolean {
        val id = track.id
        if (id != null) {
            if (id in likedIds) return true
            return selected == Destination.Liked && liked.tracks.any { it.key == track.key }
        }
        return library.data.liked.any { it.key == track.key }
    }

    fun loadLiked(offset: Int = 0) {
        if (music.profile == null) {
            liked.clear()
            likedOffset = null
            return
        }
        if (offset == 0) likedOffset = null
        liked.loadIncremental(
            scope = scope,
            startOffset = offset,
            fetch = { currentOffset ->
                likedOffset = currentOffset
                val page = music.likedSongsPage(currentOffset)
                currentCoroutineContext().ensureActive()
                likedOffset = page.nextOffset
                TrackPage(page.tracks, page.nextOffset)
            },
            onPage = { previous, updated ->
                likedIds = likedIds + updated.mapNotNull { it.id }
                player.extendQueueIfPrefix(previous, updated)
            },
        )
    }

    fun openArtist(id: Long) {
        if (id <= 0L) return
        closeAlbum()
        artistRequest?.cancel()
        artistId = id
        artistDetail = null
        artistLoading = true
        artistError = null
        artistPicker = null
        artistShowAllSongs = false
        artistSongs.clear()
        artistSongsOffset = null
        artistSongsTotal = 0
        fullPlayer = false
        queueOpen = false
        scope.launch { artistScroll.scrollToItem(0) }
        artistRequest = scope.launch {
            try {
                val detail = music.artistDetail(id)
                currentCoroutineContext().ensureActive()
                if (artistId == id) artistDetail = detail
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (artistId == id) {
                    artistError = when {
                        failure is LocalApiException && failure.code.startsWith("UPSTREAM") ->
                            "音乐服务暂时不可用，请检查网络后重试"
                        failure is IllegalStateException -> "无法连接本地音乐服务，仍可打开本地文件"
                        else -> "歌手信息加载失败，请稍后重试"
                    }
                }
            } finally {
                if (artistId == id) artistLoading = false
            }
        }
    }

    fun closeArtist() {
        artistRequest?.cancel()
        artistRequest = null
        artistSongs.clear()
        artistId = null
        artistDetail = null
        artistLoading = false
        artistError = null
        artistPicker = null
        artistShowAllSongs = false
        artistSongsOffset = null
        artistSongsTotal = 0
    }

    fun chooseArtist(track: Track) {
        val known = track.artists.filter { it.id > 0L }.distinctBy { it.id }
        if (known.isNotEmpty()) {
            chooseArtists(known)
            return
        }
        val songId = track.id
        if (songId == null || songId <= 0L) {
            notify("缺少可用的歌手信息")
            return
        }
        scope.launch {
            try {
                val resolved = music.artistsForTrack(songId)
                if (resolved.isEmpty()) notify("缺少可用的歌手信息") else chooseArtists(resolved)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notify("歌手信息获取失败，请稍后重试")
            }
        }
    }

    fun chooseArtists(artists: List<ArtistRef>) {
        val valid = artists.filter { it.id > 0L }.distinctBy { it.id }
        when {
            valid.size == 1 -> openArtist(valid.first().id)
            valid.size > 1 -> artistPicker = valid
            else -> notify("缺少可用的歌手信息")
        }
    }

    fun showArtistAllSongs(show: Boolean) {
        if (artistShowAllSongs == show) return
        artistShowAllSongs = show
        artistSongs.clear()
        artistSongsOffset = null
        artistSongsTotal = 0
        if (show) loadArtistSongs()
    }

    fun loadArtistSongs(offset: Int = 0) {
        val id = artistId ?: return
        artistSongs.loadIncremental(
            scope = scope,
            startOffset = offset,
            fetch = { currentOffset ->
                artistSongsOffset = currentOffset
                val page = music.artistSongs(id, currentOffset)
                currentCoroutineContext().ensureActive()
                artistSongsOffset = page.nextOffset
                artistSongsTotal = page.total
                TrackPage(page.tracks, page.nextOffset)
            },
            onPage = { previous, updated -> player.extendQueueIfPrefix(previous, updated) },
        )
    }

    fun openAlbum(id: Long) {
        if (id <= 0L) return
        albumRequest?.cancel()
        albumId = id
        albumDetail = null
        albumLoading = true
        albumError = null
        artistPicker = null
        fullPlayer = false
        queueOpen = false
        scope.launch { albumScroll.scrollToItem(0) }
        albumRequest = scope.launch {
            try {
                val detail = music.albumDetail(id)
                currentCoroutineContext().ensureActive()
                if (albumId == id) albumDetail = detail
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (albumId == id) {
                    albumError = when {
                        failure is LocalApiException && failure.code.startsWith("UPSTREAM") ->
                            "音乐服务暂时不可用，请检查网络后重试"
                        failure is IllegalStateException -> "无法连接本地音乐服务，仍可打开本地文件"
                        else -> "专辑信息加载失败，请稍后重试"
                    }
                }
            } finally {
                if (albumId == id) albumLoading = false
            }
        }
    }

    fun closeAlbum() {
        albumRequest?.cancel()
        albumRequest = null
        albumId = null
        albumDetail = null
        albumLoading = false
        albumError = null
    }

    fun onAboutLogoTap() {
        if (library.data.freeListenEntryUnlocked) return
        aboutLogoTaps++
        if (aboutLogoTaps < 5) return
        aboutLogoTaps = 0
        library.save(library.data.copy(freeListenEntryUnlocked = true))
        openFreeListenDialog()
    }

    fun openFreeListenDialog() {
        showFreeListenDialog = true
        refreshFreeListenRights()
    }

    fun refreshFreeListenRights() {
        scope.launch {
            freeListenLoading = true
            try {
                freeListenRights = music.freeListenRights()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The remaining-time lookup is optional; claiming can still be attempted.
            } finally {
                freeListenLoading = false
            }
        }
    }

    fun claimFreeListen() {
        if (freeListenLoading) return
        scope.launch {
            freeListenLoading = true
            try {
                val result = music.claimFreeListen()
                if (result.success) {
                    freeListenRights = runCatching { music.freeListenRights() }.getOrNull() ?: freeListenRights
                    notify("已领取免费听时长")
                } else {
                    notify(result.message.ifBlank { "领取失败，请稍后再试" })
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notify("领取失败，请稍后再试")
            } finally {
                freeListenLoading = false
            }
        }
    }

    fun setAutoClaimFreeListen(enabled: Boolean) {
        library.save(library.data.copy(autoClaimFreeListen = enabled))
        if (enabled) {
            scope.launch { checkAndAutoClaimFreeListen(isStartup = true) }
        } else {
            freeListenMonitor?.cancel()
        }
    }

    fun setCacheLimitMb(limitMb: Int) {
        val limit = limitMb.coerceIn(128, 8192)
        library.save(library.data.copy(cacheLimitMb = limit))
        audioCache.enforceLimit()
    }

    fun clearCache() {
        audioCache.clear()
        java.io.File(dataDir, "cache").deleteRecursively()
    }

    private suspend fun checkAndAutoClaimFreeListen(isStartup: Boolean) {
        if (!library.data.autoClaimFreeListen) return
        if ((music.profile?.vipLevel ?: 0) > 0) return
        try {
            val rights = music.freeListenRights()
            freeListenRights = rights
            val shouldClaim = isStartup || rights.remainingMs <= 15 * 60 * 1000L
            if (shouldClaim && !rights.upperLimit) {
                val result = music.claimFreeListen()
                if (result.success) {
                    freeListenRights = runCatching { music.freeListenRights() }.getOrNull() ?: rights
                    notify("已自动领取免费听时长")
                } else if (!isStartup) {
                    notify("未能自动领取免费听时长")
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (!isStartup) notify("未能自动领取免费听时长")
        }
    }

    fun startFreeListenMonitor() {
        freeListenMonitor?.cancel()
        if (!library.data.autoClaimFreeListen) return
        freeListenMonitor = scope.launch {
            delay(2_000)
            checkAndAutoClaimFreeListen(isStartup = true)
            while (isActive) {
                delay(5 * 60 * 1000L)
                checkAndAutoClaimFreeListen(isStartup = false)
            }
        }
    }

    fun navigate(target: Destination) {
        closeAlbum()
        closeArtist()
        if (target == selected && playlist == null && !fullPlayer) scope.launch { lists.getValue(target).scrollToItem(0) }
        selected = target
        playlist = null
        detail.clear()
        filter = ""
        fullPlayer = false
        volumeOpen = false
        queueOpen = false
        if (target == Destination.Liked) loadLiked()
        if (target == Destination.Search) {
            if (submitted.isEmpty()) searchFocus++
            lyrics = false
            if (hot.isEmpty()) scope.launch { optional { hot = music.hot() } }
        }
    }

    fun search(keyword: String, offset: Int = 0) {
        val text = keyword.trim().take(200)
        if (text.isBlank()) return
        if (offset == 0) {
            navigate(Destination.Search)
            searchTab = SearchTab.Songs
            submitted = text
            query = text
            results.clear()
            searchOffset = null
            searchCollectionsRequest?.cancel()
            searchCollections = emptyList()
            searchCollectionsLoading = false
            searchCollectionsError = null
            searchCollectionsOffset = null
            val history = (listOf(text) + library.data.searches).distinct().take(12)
            library.save(library.data.copy(searches = history))
            scope.launch { lists.getValue(Destination.Search).scrollToItem(0) }
        }
        loadSearch(text, offset)
    }

    fun selectSearchTab(tab: SearchTab) {
        if (searchTab == tab) return
        searchTab = tab
        results.clear()
        searchOffset = null
        searchCollectionsRequest?.cancel()
        searchCollections = emptyList()
        searchCollectionsLoading = false
        searchCollectionsError = null
        searchCollectionsOffset = null
        if (submitted.isNotBlank()) loadSearch(submitted, 0)
    }

    private fun loadSearch(text: String, offset: Int) {
        if (searchTab == SearchTab.Songs) {
            results.load(scope) {
                val page = music.search(text, offset)
                currentCoroutineContext().ensureActive()
                searchOffset = (offset + 30).takeIf { page.hasMore == true && page.songs.isNotEmpty() && it <= 100_000 }
                (results.tracks + page.songs.map { Track.online(it) }).distinctBy { it.key }
            }
            return
        }
        searchCollectionsRequest?.cancel()
        searchCollectionsLoading = true
        searchCollectionsError = null
        searchCollectionsRequest = scope.launch {
            try {
                val page = music.searchCollections(text, searchTab, offset)
                currentCoroutineContext().ensureActive()
                searchCollections = if (offset == 0) page.items
                else (searchCollections + page.items).distinctBy { it.id }
                searchCollectionsOffset = page.nextOffset
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                searchCollectionsError = "搜索失败，请检查网络后重试"
            } finally {
                if (isActive) searchCollectionsLoading = false
            }
        }
    }

    fun open(item: Playlist, offset: Int = 0) {
        if (item.id == DAILY && music.profile == null) {
            login = true
            return
        }
        if (offset == 0) {
            detail.clear()
            playlist = item
            playlistOffset = null
            filter = ""
            scope.launch { detailScroll.scrollToItem(0) }
        }
        if (item.id == DAILY || item.id == NEW || item.id == DISCOVERY) {
            detail.load(scope) {
                when (item.id) {
                    DAILY -> music.daily()
                    DISCOVERY -> discovery.tracks.ifEmpty { music.discover() }
                    else -> discovery.tracks.ifEmpty { music.discover() }
                }
            }
            return
        }
        detail.loadIncremental(
            scope = scope,
            startOffset = offset,
            fetch = { currentOffset ->
                playlistOffset = currentOffset
                val page = music.playlist(item.id, currentOffset)
                currentCoroutineContext().ensureActive()
                playlistOffset = page.nextOffset
                TrackPage(page.songs.map { Track.online(it) }, page.nextOffset)
            },
            onPage = { previous, updated -> player.extendQueueIfPrefix(previous, updated) },
        )
    }

    fun playCard(item: Playlist) {
        if (item.id == DAILY && music.profile == null) {
            login = true
            return
        }
        playListRequest?.cancel()
        queueExtensionJob?.cancel()
        playListRequest = scope.launch {
            loadingCard = item.id
            try {
                val tracks: List<Track>
                var nextOffset: Int? = null
                when (item.id) {
                    DAILY -> tracks = music.daily()
                    NEW -> tracks = discovery.tracks.ifEmpty { music.discover() }
                    DISCOVERY -> tracks = discovery.tracks.ifEmpty { music.discover() }
                    else -> {
                        val page = music.playlist(item.id, 0)
                        tracks = page.songs.map { Track.online(it) }
                        nextOffset = page.nextOffset
                    }
                }
                ensureActive()
                playListRequest = null
                if (tracks.isNotEmpty()) {
                    player.play(tracks.first(), tracks)
                    nextOffset?.let { extendPlaylistQueueInBackground(item.id, tracks, it) }
                } else {
                    notify("歌单暂无歌曲")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notify("歌单加载失败，请重试")
            } finally {
                if (loadingCard == item.id) loadingCard = null
            }
        }
    }

    private fun extendPlaylistQueueInBackground(id: Long, initial: List<Track>, nextOffset: Int) {
        queueExtensionJob?.cancel()
        queueExtensionJob = scope.launch {
            var previous = initial
            var offset: Int? = nextOffset
            while (offset != null) {
                val currentOffset = offset
                val page = try {
                    music.playlist(id, currentOffset)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    break
                }
                currentCoroutineContext().ensureActive()
                val updated = (previous + page.songs.map { Track.online(it) }).distinctBy { it.key }
                player.extendQueueIfPrefix(previous, updated)
                previous = updated
                val next = page.nextOffset
                if (next == null || next <= currentOffset) break
                offset = next
            }
        }
    }

    private suspend fun optional(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Other shelves and the local library remain available independently.
        }
    }

    fun reload() {
        discovery.load(scope, music::discover)
        shelves?.cancel()
        shelves = scope.launch {
            launch { optional { charts = music.charts() } }
            launch { optional { recommended = music.recommendations() } }
            launch { optional { homePersonalized = music.homeSongs() } }
            if (music.profile != null) {
                launch { optional { likedIds = music.likedSongIds() } }
                launch { optional { mine = music.library() } }
                launch { optional { homeDaily = music.daily() } }
            } else {
                likedIds = emptySet()
                liked.clear()
                likedOffset = null
                homeDaily = emptyList()
            }
        }
        if (music.profile != null && selected == Destination.Liked && playlist == null) loadLiked()
        startFreeListenMonitor()
    }

    fun signOut() {
        playListRequest?.cancel()
        if (!music.logout()) notify("已退出，但无法清除本地登录记录，请检查目录权限")
        likedIds = emptySet()
        liked.clear()
        likedOffset = null
        mine = emptyList()
        homeDaily = emptyList()
        homePersonalized = emptyList()
        recommended = emptyList()
        freeListenMonitor?.cancel()
        freeListenRights = null
        showFreeListenDialog = false
        navigate(Destination.Mine)
        results.clear()
        submitted = ""
        reload()
    }

    fun refresh() {
        albumId?.let { openAlbum(it); return }
        artistId?.let { openArtist(it); return }
        val item = playlist
        when {
            item != null -> open(item)
            selected == Destination.Search -> search(submitted)
            selected == Destination.Liked -> loadLiked()
            selected == Destination.Home || selected == Destination.Mine -> reload()
        }
    }

    fun back(): Boolean {
        when {
            queueOpen -> queueOpen = false
            fullPlayer -> fullPlayer = false
            albumId != null -> closeAlbum()
            artistId != null -> closeArtist()
            playlist != null -> navigate(selected)
            lyrics -> lyrics = false
            else -> return false
        }
        return true
    }

    companion object {
        const val DAILY = -1L
        const val NEW = -2L
        const val DISCOVERY = -3L
    }
}

@Composable
private fun NocturnDesktop(
    window: Frame,
    shortcuts: WindowShortcuts,
    appScope: ApplicationScope,
    showMainWindow: () -> Unit,
) {
    val dataFolder = remember { desktopDataFolder() }
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(java.io.File(dataFolder, "cache/coil").toOkioPath())
                    .maxSizeBytes(IMAGE_CACHE_LIMIT_MB.toLong() * 1024 * 1024)
                    .build()
            }
            .build()
    }
    val scope = rememberCoroutineScope()
    val runtime = remember { DesktopRuntime() }
    val snackbar = remember { SnackbarHostState() }
    fun notify(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message, withDismissAction = true)
        }
    }
    val library = remember {
        LibraryStore(java.io.File(dataFolder, "library.json")) { notify("无法读写本地音乐库") }
    }
    val playbackStore = remember {
        PlaybackStore(java.io.File(dataFolder, "playback.json")) { notify("无法读写播放状态") }
    }
    var playbackReady by remember { mutableStateOf(false) }
    val ui = remember {
        val sessions = createSessionStore(java.nio.file.Path.of(dataFolder, "session.enc"))
        val guestSessions = createSessionStore(java.nio.file.Path.of(dataFolder, "guest.enc"))
        DesktopState(scope, Music(sessions, guestSessions, runtime::start), library, dataFolder, ::notify)
    }
    MprisBridge(ui.player, showMainWindow)
    appScope.DesktopTray(ui, showMainWindow)
    val focusManager = LocalFocusManager.current
    fun openFiles() {
        val chooser = FileDialog(window, "打开本地音乐", FileDialog.LOAD).apply {
            isMultipleMode = true
            file = "*.mp3;*.wav;*.m4a"
        }
        val chosen = try {
            chooser.isVisible = true
            chooser.files.toList()
        } finally {
            chooser.dispose()
        }
        if (chosen.isEmpty()) return
        val imported = chosen.filter { it.extension.lowercase() in setOf("mp3", "wav", "m4a") }.map(Track::local)
        if (imported.size != chosen.size) ui.notify("可打开 MP3、WAV 和 M4A 文件")
        if (imported.isEmpty()) return
        val files = (imported + library.data.local).distinctBy { it.key }
        library.save(library.data.copy(local = files))
        ui.navigate(Destination.Local)
        scope.launch { ui.lists.getValue(Destination.Local).scrollToItem(0) }
        ui.player.play(files.first(), files)
    }


    DisposableEffect(Unit) {
        onDispose {
            playbackStore.save(ui.player.playbackSnapshot())
            playbackStore.close()
            ui.player.close()
            runtime.close()
            library.close()
        }
    }
    LaunchedEffect(Unit) {
        ui.reload()
        try {
            if (ui.music.restore()) {
                ui.login = false
                ui.reload()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notify("暂时无法恢复登录，已保留登录记录")
        } catch (_: LinkageError) {
            notify("无法使用本机登录存储，请重新扫码")
        }
        val savedPlayback = try {
            withContext(Dispatchers.IO) { playbackStore.load() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (savedPlayback != null) ui.player.restorePlayback(savedPlayback)
        playbackReady = true
    }
    LaunchedEffect(playbackReady, ui.player) {
        if (!playbackReady) return@LaunchedEffect
        snapshotFlow {
            PlaybackSaveTrigger(
                currentKey = ui.player.current?.key,
                queue = ui.player.queue,
                playing = ui.player.playing,
                loading = ui.player.loading,
                volume = ui.player.volume,
                muted = ui.player.muted,
                speed = ui.player.speed,
                mode = ui.player.mode,
            )
        }.collectLatest {
            delay(250)
            playbackStore.save(ui.player.playbackSnapshot())
        }
    }
    LaunchedEffect(playbackReady, ui.player) {
        if (!playbackReady) return@LaunchedEffect
        while (isActive) {
            delay(5_000)
            if (ui.player.playing) playbackStore.save(ui.player.playbackSnapshot())
        }
    }
    fun shortcut(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || event.isAltPressed) return false
        val key = event.key
        val player = ui.player
        val step = if (event.isShiftPressed) 30_000L else 5_000L
        when {
            key == Key.Escape && ui.editing -> focusManager.clearFocus()
            key == Key.Escape -> return ui.back()
            event.isCtrlPressed && key == Key.F -> {
                ui.navigate(Destination.Search)
                ui.searchFocus++
            }
            event.isCtrlPressed && key == Key.O -> openFiles()
            event.isCtrlPressed && key == Key.One -> ui.navigate(Destination.Home)
            event.isCtrlPressed && key == Key.Two -> ui.navigate(Destination.Search)
            event.isCtrlPressed && key == Key.Three -> ui.navigate(Destination.Mine)
            event.isCtrlPressed && key == Key.Four -> ui.navigate(Destination.Queue)
            event.isCtrlPressed && key == Key.R || key == Key.F5 -> ui.refresh()
            ui.editing -> return false
            event.isCtrlPressed && key == Key.M -> player.toggleMute()
            event.isCtrlPressed && key == Key.DirectionLeft -> player.previous()
            event.isCtrlPressed && key == Key.DirectionRight -> player.next()
            event.isCtrlPressed -> return false
            key == Key.Spacebar -> player.toggle()
            key == Key.DirectionLeft -> player.seek(player.positionMs - step)
            key == Key.DirectionRight -> player.seek(player.positionMs + step)
            else -> return false
        }
        return true
    }
    SideEffect {
        ui.openFiles = ::openFiles
        ui.toggleMaximize = {
            window.extendedState = if (window.extendedState and Frame.MAXIMIZED_BOTH == Frame.MAXIMIZED_BOTH) {
                Frame.NORMAL
            } else {
                Frame.MAXIMIZED_BOTH
            }
        }
        shortcuts.handler = ::shortcut
    }
    DesktopShell(ui, snackbar)
}

@Composable
internal fun DesktopShell(ui: DesktopState, snackbar: SnackbarHostState) {
    var expanded by remember { mutableStateOf(true) }
    val player = ui.player
    val current = player.current
    val liked = current?.let(ui::liked) == true
    val like: () -> Unit = { if (current != null) ui.like(current) }
    val queue = { ui.queueOpen = !ui.queueOpen }
    val animationsEnabled = LocalAnimationsEnabled.current
    MaterialExpressiveTheme(
        colorScheme = colorSchemeFor(ui.library.data.palette, ui.library.data.dark),
        typography = NocturnTypography, shapes = NocturnShapes,
        motionScheme = if (animationsEnabled) MotionScheme.expressive() else InstantMotionScheme,
    ) {
        Surface(Modifier.fillMaxSize()) {
            Box {
                val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
                val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                AnimatedContent(
                    targetState = ui.fullPlayer && current != null,
                    transitionSpec = {
                        if (targetState) {
                            (slideInVertically(spatial) { it } + fadeIn(effects)) togetherWith fadeOut(effects)
                        } else {
                            (fadeIn(effects) togetherWith slideOutVertically(spatial) { it }).apply {
                                targetContentZIndex = -1f
                            }
                        }
                    },
                    label = "desktop-player",
                ) { expandedPlayer ->
                    if (expandedPlayer) {
                        if (current != null) NowPlaying(ui, current)
                    } else Column {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val roomy = maxHeight >= 740.dp
                            val wide = maxWidth >= 840.dp
                            val lyrics = ui.lyrics && current != null
                            val expandable = wide && (!lyrics || maxWidth >= 1000.dp)
                            Row(Modifier.fillMaxSize()) {
                                DesktopSidebar(ui, expandable && expanded, expandable, roomy) { expanded = !expanded }
                                Column(Modifier.weight(1f)) {
                                    TopBar(ui)
                                    when {
                                        ui.albumId != null -> AlbumScreen(ui)
                                        ui.artistId != null -> ArtistScreen(ui)
                                        ui.playlist != null -> TrackList(ui)
                                        ui.selected == Destination.Home -> Home(ui)
                                        ui.selected == Destination.Mine -> MyLibrary(ui)
                                        ui.selected == Destination.Settings -> SettingsScreen(ui)
                                        ui.selected == Destination.Search && ui.submitted.isEmpty() -> SearchSuggestions(ui)
                                        ui.selected == Destination.Search -> SearchResultScreen(ui)
                                        else -> TrackList(ui)
                                    }
                                }
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = wide && lyrics,
                                    enter = if (animationsEnabled) {
                                        expandHorizontally(expandFrom = Alignment.End) + fadeIn()
                                    } else EnterTransition.None,
                                    exit = if (animationsEnabled) {
                                        shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut()
                                    } else ExitTransition.None,
                                ) {
                                    Lyrics(player, Modifier.width(320.dp)) { ui.lyrics = false }
                                }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !wide && lyrics,
                                enter = if (animationsEnabled) {
                                    slideInHorizontally { it } + fadeIn()
                                } else EnterTransition.None,
                                exit = if (animationsEnabled) {
                                    slideOutHorizontally { it } + fadeOut()
                                } else ExitTransition.None,
                            ) {
                                Lyrics(player, Modifier.fillMaxSize()) { ui.lyrics = false }
                            }
                        }
                        DesktopPlayerBar(
                            player, ui.lyrics, { ui.lyrics = !ui.lyrics }, liked, like, queue,
                            onArtistClick = ui::chooseArtist,
                        ) {
                            if (current != null) ui.fullPlayer = true
                        }
                    }
                }
                QueueOverlay(ui)
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp))
            }
        }
        if (ui.help) ShortcutDialog { ui.help = false }
        if (ui.login) LoginDialog(ui)
        ui.artistPicker?.let { artists ->
            ArtistPickerDialog(
                artists = artists,
                onSelect = { id ->
                    ui.artistPicker = null
                    ui.openArtist(id)
                },
                onDismiss = { ui.artistPicker = null },
            )
        }
        if (ui.showFreeListenDialog) FreeListenDialog(
            visible = true,
            rights = ui.freeListenRights,
            isLoading = ui.freeListenLoading,
            autoClaim = ui.library.data.autoClaimFreeListen,
            onAutoClaimChange = ui::setAutoClaimFreeListen,
            onClaim = ui::claimFreeListen,
            onDismiss = { ui.showFreeListenDialog = false },
        )
    }
}

@Composable
private fun Lyrics(player: DesktopPlayer, modifier: Modifier, onClose: () -> Unit) {
    val track = player.current ?: return
    DesktopLyricsPanel(track, player, onClose, modifier.fillMaxHeight())
}
