package dev.nocturn.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.ui.components.SongListDensity as Density
import dev.nocturn.app.ui.util.formatDate

@Composable
internal fun AlbumScreen(ui: DesktopState) {
    val detail = ui.albumDetail
    if (detail == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                ui.albumLoading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("正在加载专辑信息…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ui.albumError != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ui.albumError.orEmpty())
                    Spacer(Modifier.height(8.dp))
                    Button({ ui.albumId?.let(ui::openAlbum) }) { Text("重试") }
                }
                else -> Text("找不到这张专辑", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }

    val tracks = remember(detail) { detail.songs.map(Track::online) }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = ui.albumScroll,
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item { AlbumHeader(ui, detail, tracks) }
        if (tracks.isNotEmpty()) {
            item { Section("歌曲") }
            itemsIndexed(tracks, key = { _, track -> track.key }) { index, track ->
                Row(Modifier.fillMaxWidth().padding(horizontal = Density.listHorizontalPadding)) {
                    SongRow(ui, track, tracks, Modifier.weight(1f), index + 1, duration = true)
                }
            }
        }
    }
}

@Composable
private fun AlbumHeader(ui: DesktopState, detail: AlbumDetail, tracks: List<Track>) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            modifier = Modifier.size(160.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            val cover = mediaUri(detail.coverUrl)?.toString()
            if (cover != null) {
                AsyncImage(
                    model = cover + (if ('?' in cover) "&" else "?") + "param=320y320",
                    contentDescription = detail.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "专辑",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                detail.name,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.artistText.isNotBlank()) {
                Text(
                    detail.artistText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (detail.artists.any { it.id > 0L }) {
                        Modifier.clickable(onClickLabel = "查看歌手") { ui.chooseArtists(detail.artists) }
                    } else {
                        Modifier
                    },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                formatDate(detail.publishTime)?.let { Text("发行于 $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("${tracks.size} 首", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                detail.company?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!detail.description.isNullOrBlank()) {
                Text(
                    detail.description.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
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
