@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.nocturn.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
internal fun SearchResultScreen(ui: DesktopState) {
    Column(Modifier.fillMaxSize()) {
        val tabs = SearchTab.entries
        SingleChoiceSegmentedButtonRow(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            tabs.forEachIndexed { index, tab ->
                SegmentedButton(
                    selected = ui.searchTab == tab,
                    onClick = { ui.selectSearchTab(tab) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                    icon = {},
                    label = { Text(tab.label, maxLines = 1) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ui.searchTab == SearchTab.Songs) {
                TrackList(ui)
            } else {
                SearchCollections(ui)
            }
        }
    }
}

@Composable
private fun SearchCollections(ui: DesktopState) {
    val scroll = ui.lists.getValue(Destination.Search)
    val items = ui.searchCollections
    LazyColumn(
        Modifier.fillMaxSize(),
        state = scroll,
        contentPadding = PaddingValues(vertical = 12.dp),
    ) {
        if (items.isEmpty() && ui.searchCollectionsLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (items.isEmpty() && ui.searchCollectionsError != null) {
            item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ui.searchCollectionsError.orEmpty())
                    TextButton({ ui.search(ui.submitted) }) { Text("重试") }
                }
            }
        } else if (items.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("没有找到匹配的${ui.searchTab.label}")
                }
            }
        }
        items(items, key = { "${it.kind}-${it.id}" }) { item ->
            SearchCollectionRow(ui, item)
        }
        if (items.isNotEmpty() && ui.searchCollectionsLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (items.isNotEmpty() && ui.searchCollectionsError != null) {
            item {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    TextButton({ ui.search(ui.submitted, ui.searchCollectionsOffset ?: 0) }) {
                        Text("加载失败，点击重试")
                    }
                }
            }
        } else if (ui.searchCollectionsOffset != null) {
            item {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    TextButton({ ui.search(ui.submitted, ui.searchCollectionsOffset ?: 0) }) { Text("加载更多") }
                }
            }
        }
    }
}

@Composable
private fun SearchCollectionRow(ui: DesktopState, item: SearchCollection) {
    Surface(
        onClick = {
            when (item.kind) {
                SearchTab.Playlists -> ui.open(Playlist(item.id, item.name, item.cover, item.subtitle))
                SearchTab.Albums -> ui.openAlbum(item.id)
                SearchTab.Artists -> ui.openArtist(item.id)
                SearchTab.Songs -> Unit
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val shape = if (item.kind == SearchTab.Artists) CircleShape else MaterialTheme.shapes.small
            Surface(modifier = Modifier.size(56.dp), shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                if (item.cover != null) {
                    AsyncImage(
                        model = item.cover + (if ('?' in item.cover) "&" else "?") + "param=112y112",
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
