@file:OptIn(ExperimentalLayoutApi::class)

package dev.nocturn.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.nocturn.app.data.model.AlbumSummary
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.ui.components.SongListDensity as Density
import dev.nocturn.app.ui.util.LocalAnimationsEnabled
import dev.nocturn.app.ui.util.formatCount
import dev.nocturn.app.ui.util.formatDate
import kotlinx.coroutines.launch

@Composable
internal fun ArtistScreen(ui: DesktopState) {
    val detail = ui.artistDetail
    if (detail == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                ui.artistLoading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("正在加载歌手信息…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ui.artistError != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ui.artistError.orEmpty())
                    Spacer(Modifier.height(8.dp))
                    Button({ ui.artistId?.let(ui::openArtist) }) { Text("重试") }
                }
                else -> Text("找不到这位歌手", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }

    val hotTracks = remember(detail) { detail.hotSongs.map(Track::online) }
    val tracks = if (ui.artistShowAllSongs) ui.artistSongs.tracks else hotTracks
    LazyColumn(
        Modifier.fillMaxSize(),
        state = ui.artistScroll,
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item { ArtistHeader(ui, detail, tracks) }
        item { ArtistSongModeRow(ui) }
        if (ui.artistShowAllSongs && tracks.isEmpty()) {
            item {
                PageStatus(
                    ui.artistSongs,
                    "暂无歌曲",
                    { ui.loadArtistSongs(ui.artistSongsOffset ?: 0) },
                )
            }
        } else if (tracks.isNotEmpty()) {
            itemsIndexed(tracks, key = { _, track -> track.key }) { index, track ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Density.listHorizontalPadding),
                ) {
                    SongRow(ui, track, tracks, Modifier.weight(1f), index + 1, duration = true)
                }
            }
        }
        if (ui.artistShowAllSongs && tracks.isNotEmpty() && ui.artistSongsOffset != null) {
            item {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    when {
                        ui.artistSongs.loading -> CircularProgressIndicator()
                        ui.artistSongs.error != null -> TextButton({ ui.loadArtistSongs(ui.artistSongsOffset ?: 0) }) {
                            Text("加载失败，点击重试")
                        }
                    }
                }
            }
        }
        if (detail.albums.isNotEmpty()) {
            item { Section("专辑") }
            item { ArtistAlbums(ui, detail.albums) }
        }
    }
}

@Composable
private fun ArtistSongModeRow(ui: DesktopState) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = !ui.artistShowAllSongs,
            onClick = { ui.showArtistAllSongs(false) },
            label = { Text("热门歌曲") },
        )
        FilterChip(
            selected = ui.artistShowAllSongs,
            onClick = { ui.showArtistAllSongs(true) },
            label = { Text("全部歌曲") },
        )
        if (ui.artistShowAllSongs && ui.artistSongsTotal > 0) {
            Text(
                "${ui.artistSongsTotal} 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ArtistHeader(ui: DesktopState, detail: ArtistDetail, tracks: List<Track>) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AccountAvatar(detail.avatarUrl, detail.name, 112.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                detail.name,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.briefDescription.isNullOrBlank()) {
                Text(
                    detail.briefDescription.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                ArtistStat("粉丝", formatCount(detail.fansCount))
                ArtistStat("专辑", detail.albumCount.toString())
                ArtistStat("歌曲", detail.songCount.toString())
            }
            if (tracks.isNotEmpty()) {
                FilledTonalButton(
                    onClick = { ui.player.play(tracks.first(), tracks) },
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("播放全部")
                }
            }
        }
    }
}

@Composable
private fun ArtistStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ArtistAlbums(ui: DesktopState, albums: List<AlbumSummary>) {
    var showAll by remember(albums) { mutableStateOf(false) }
    var rightClicks by remember(albums) { mutableIntStateOf(0) }
    var showViewAll by remember(albums) { mutableStateOf(false) }
    if (showAll) {
        ArtistAllAlbums(ui, albums) { showAll = false }
        return
    }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val animationsEnabled = LocalAnimationsEnabled.current
    LaunchedEffect(albums) { state.scrollToItem(0) }
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val available = maxWidth.value - 40f - if (showViewAll) 96f else 0f
            val slots = (available / (148f + 12f)).toInt().coerceAtLeast(1)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        state = state,
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(albums, key = { it.id }) { album ->
                            AlbumCard(ui, album)
                        }
                    }
                    if (state.canScrollBackward) {
                        FilledTonalIconButton(
                            onClick = {
                                scope.launch {
                                    val target = (state.firstVisibleItemIndex - slots).coerceAtLeast(0)
                                    if (animationsEnabled) state.animateScrollToItem(target) else state.scrollToItem(target)
                                }
                            },
                            modifier = Modifier.align(Alignment.CenterStart).size(48.dp),
                        ) { Icon(Icons.Outlined.ChevronLeft, "向左浏览专辑") }
                    }
                    if (!showViewAll && state.canScrollForward) {
                        FilledTonalIconButton(
                            onClick = {
                                rightClicks++
                                val target = minOf(state.firstVisibleItemIndex + slots, albums.lastIndex)
                                if (rightClicks >= 2 && target < albums.lastIndex) showViewAll = true
                                scope.launch {
                                    if (animationsEnabled) state.animateScrollToItem(target) else state.scrollToItem(target)
                                }
                            },
                            modifier = Modifier.align(Alignment.CenterEnd).size(48.dp),
                        ) { Icon(Icons.Outlined.ChevronRight, "向右浏览专辑") }
                    }
                }
                if (showViewAll) {
                    TextButton(
                        onClick = { showAll = true },
                        modifier = Modifier.padding(end = 8.dp),
                    ) { Text("查看全部") }
                }
            }
        }
    }
}

@Composable
private fun ArtistAllAlbums(ui: DesktopState, albums: List<AlbumSummary>, onCollapse: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "全部专辑 · ${albums.size} 张",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCollapse) { Text("收起") }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            albums.forEach { album ->
                AlbumCard(ui, album)
            }
        }
    }
}

@Composable
private fun AlbumCard(ui: DesktopState, album: AlbumSummary) {
    Column(
        Modifier.width(148.dp).clickable(onClickLabel = "查看专辑") { ui.openAlbum(album.id) },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            modifier = Modifier.size(148.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            val cover = mediaUri(album.coverUrl)?.toString()
            if (cover != null) {
                AsyncImage(
                    model = cover + (if ('?' in cover) "&" else "?") + "param=296y296",
                    contentDescription = album.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(
            album.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = listOfNotNull(
            formatDate(album.publishTime)?.let { "发行于 $it" },
            album.trackCount.takeIf { it > 0 }?.let { "$it 首" },
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ArtistPickerDialog(
    artists: List<ArtistRef>,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择歌手") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                artists.forEach { artist ->
                    TextButton(
                        onClick = { onSelect(artist.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(artist.name) }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("取消") } },
    )
}
