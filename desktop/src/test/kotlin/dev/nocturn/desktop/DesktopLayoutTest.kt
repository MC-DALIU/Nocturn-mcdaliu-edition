@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.nocturn.desktop

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.AlbumSummary
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.Song
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class DesktopLayoutTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun queueAndPlayerTransitionsReturnToTheLibrary() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "library.json")) { error("library write failed") }
        val ui = DesktopState(scope, Music { awaitCancellation() }, library) {}
        val tracks = List(14) { Track("夜行 ${it + 1}", "钢琴", 120000, id = it + 1L) }
        ui.player.play(tracks[8], tracks)
        val scene = ImageComposeScene(1100, 720) { DesktopShell(ui, remember { SnackbarHostState() }) }
        var time = 0L
        fun frames(count: Int) {
            repeat(count) { scene.render(time.also { time += 50_000_000L }).close() }
        }
        try {
            frames(3)
            ui.lyrics = true
            frames(12)
            ui.fullPlayer = true
            frames(15)
            ui.queueOpen = true
            frames(15)
            scene.render(time).use { image ->
                requireNotNull(image.encodeToData()).use {
                    File("build/screenshots").apply { mkdirs() }.resolve("queue.png").writeBytes(it.bytes)
                }
            }
            repeat(3) {
                assertTrue(ui.back())
                frames(15)
            }
            assertTrue(!ui.queueOpen && !ui.fullPlayer && !ui.lyrics)
        } finally {
            scene.close()
            ui.player.close()
            scope.cancel()
            library.close()
        }
    }

    @Test
    fun renderCompactMediumAndExpandedShellWithoutNetwork() {
        val root = File("build/screenshots").apply { mkdirs() }
        val tracks = List(16) { Track("夜行 " + (it + 1), "钢琴 · Nocturn", 201000, id = it + 1L) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "library.json")) { error("library write failed") }
        val ui = DesktopState(scope, Music { error("unexpected network") }, library) {}
        ui.discovery.load(scope) { tracks }
        ui.charts = List(6) { Playlist(it + 1L, "新歌榜", null, "每天更新") }
        try {
            for (width in listOf(480, 760, 839, 840, 1240)) {
                library.save(library.data.copy(dark = width != 760))
                val scene = ImageComposeScene(width, 720, density = Density(1f, if (width == 839) 2f else 1f)) {
                    DesktopShell(ui, remember { SnackbarHostState() })
                }
                try {
                    scene.render(0L).use { image ->
                        requireNotNull(image.encodeToData()).use { png ->
                            assertTrue(png.bytes.isNotEmpty())
                            File(root, "desktop-$width.png").writeBytes(png.bytes)
                        }
                    }
                } finally {
                    scene.close()
                }
            }
        } finally {
            ui.player.close()
            scope.cancel()
            library.close()
        }
    }

    @Test
    fun rendersSettingsPageWithoutNetwork() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "settings-library.json")) { error("library write failed") }
        val ui = DesktopState(scope, Music { error("unexpected network") }, library) {}
        ui.selected = Destination.Settings
        ui.library.save(ui.library.data.copy(freeListenEntryUnlocked = true))
        val scene = ImageComposeScene(1100, 900) { DesktopShell(ui, remember { SnackbarHostState() }) }
        try {
            scene.render(0L).use { image ->
                requireNotNull(image.encodeToData()).use { png ->
                    assertTrue(png.bytes.isNotEmpty())
                    File("build/screenshots").apply { mkdirs() }.resolve("settings.png").writeBytes(png.bytes)
                }
            }
        } finally {
            scene.close()
            ui.player.close()
            scope.cancel()
            library.close()
        }
    }

    @Test
    fun rendersArtistPageWithoutNetwork() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "artist-library.json")) { error("library write failed") }
        val ui = DesktopState(scope, Music { error("unexpected network") }, library) {}
        val artist = ArtistRef(6452L, "周杰伦")
        ui.artistId = 6452L
        ui.artistDetail = ArtistDetail(
            id = 6452L,
            name = "周杰伦",
            avatarUrl = null,
            briefDescription = "华语流行乐男歌手",
            albumCount = 49,
            songCount = 591,
            fansCount = 19_344_097L,
            hotSongs = listOf(
                Song(
                    id = 347230L,
                    name = "海阔天空",
                    artists = listOf(artist),
                    album = AlbumRef(1L, "专辑", null),
                    durationMs = 326_000L,
                ),
            ),
            albums = listOf(AlbumSummary(1L, "专辑", null, "周杰伦", 13, publishTime = 1_774_409_488_576L)),
        )
        val scene = ImageComposeScene(1100, 900) { DesktopShell(ui, remember { SnackbarHostState() }) }
        try {
            scene.render(0L).use { image ->
                requireNotNull(image.encodeToData()).use { png ->
                    assertTrue(png.bytes.isNotEmpty())
                    File("build/screenshots").apply { mkdirs() }.resolve("artist.png").writeBytes(png.bytes)
                }
            }
        } finally {
            scene.close()
            ui.player.close()
            scope.cancel()
            library.close()
        }
    }

    @Test
    fun rendersAlbumPageWithoutNetwork() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "album-library.json")) { error("library write failed") }
        val ui = DesktopState(scope, Music { error("unexpected network") }, library) {}
        val artist = ArtistRef(6452L, "周杰伦")
        ui.albumId = 403900711L
        ui.albumDetail = AlbumDetail(
            id = 403900711L,
            name = "太阳之子",
            coverUrl = null,
            artists = listOf(artist),
            artistText = "周杰伦",
            publishTime = 1_774_409_488_576L,
            company = "杰威尔",
            description = "专辑简介",
            songs = listOf(
                Song(
                    id = 3448159511L,
                    name = "太阳之子",
                    artists = listOf(artist),
                    album = AlbumRef(403900711L, "太阳之子", null),
                    durationMs = 297_371L,
                ),
            ),
        )
        val scene = ImageComposeScene(1100, 900) { DesktopShell(ui, remember { SnackbarHostState() }) }
        try {
            scene.render(0L).use { image ->
                requireNotNull(image.encodeToData()).use { png ->
                    assertTrue(png.bytes.isNotEmpty())
                    File("build/screenshots").apply { mkdirs() }.resolve("album.png").writeBytes(png.bytes)
                }
            }
        } finally {
            scene.close()
            ui.player.close()
            scope.cancel()
            library.close()
        }
    }
}
