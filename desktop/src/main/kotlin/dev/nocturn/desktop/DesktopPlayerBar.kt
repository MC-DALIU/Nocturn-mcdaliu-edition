@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.nocturn.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nocturn.app.ui.theme.NocturnText
import dev.nocturn.app.ui.util.LocalAnimationsEnabled
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
internal fun DesktopPlayerBar(
    player: DesktopPlayer,
    lyricsOpen: Boolean,
    onLyrics: () -> Unit,
    liked: Boolean,
    onLike: () -> Unit,
    onQueue: () -> Unit,
    onArtistClick: (Track) -> Unit,
    onExpand: () -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth().volumeWheel(player).testTag("desktop-player-bar"),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        BoxWithConstraints {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val wide = maxWidth >= 840.dp * fontScale
            val showDetails = maxWidth >= 580.dp + 80.dp * (fontScale - 1f)
            val showMode = maxWidth >= 680.dp
            val inlineVolume = maxWidth >= 1100.dp
            val timelineMax = maxWidth * 0.4f
            val summaryWidth = when {
                wide -> (maxWidth * 0.18f).coerceIn(216.dp, 320.dp) + 80.dp * (fontScale - 1f)
                showDetails -> 160.dp + 80.dp * (fontScale - 1f)
                else -> 48.dp
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = if (wide) 20.dp else 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 6.dp),
            ) {
                Row(Modifier.width(summaryWidth), verticalAlignment = Alignment.CenterVertically) {
                    TrackSummary(
                        player, wide, showDetails, onArtistClick, onExpand,
                        Modifier.weight(1f).clip(MaterialTheme.shapes.small),
                    )
                }
                LikeAction(liked, onLike, enabled = player.current != null)
                Transport(player)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Timeline(player, Modifier.widthIn(max = timelineMax).fillMaxWidth())
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showMode) ModeMenu(player)
                    Volume(player, inlineVolume, if (inlineVolume) 100.dp else 100.dp)
                    LyricsButton(lyricsOpen, player.current != null, onLyrics)
                    ActionIcon(Icons.AutoMirrored.Outlined.QueueMusic, "播放队列", onClick = onQueue)
                }
            }
        }
    }
}

/** Wheel over the player bar adjusts volume by one percentage point per notch. */
internal fun Modifier.volumeWheel(player: DesktopPlayer): Modifier = pointerInput(player) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type != PointerEventType.Scroll) continue
            val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
            if (delta == 0f) continue
            event.changes.forEach { it.consume() }
            player.adjustVolume(if (delta < 0f) 1 else -1)
        }
    }
}

@Composable
private fun LikeAction(liked: Boolean, onLike: () -> Unit, enabled: Boolean = true) {
    ActionIcon(if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
        if (liked) "取消喜欢" else "喜欢", enabled = enabled, onClick = onLike)
}

@Composable
private fun LyricsButton(open: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconToggleButton(checked = open, enabled = enabled, onCheckedChange = { onClick() },
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )) {
        Icon(if (open) Icons.Filled.Lyrics else Icons.Outlined.Lyrics, if (open) "收起歌词" else "显示歌词")
    }
}

private val PlayMode.icon: ImageVector get() = when (this) {
    PlayMode.Order -> Icons.AutoMirrored.Outlined.PlaylistPlay
    PlayMode.Loop -> Icons.Outlined.Repeat
    PlayMode.Single -> Icons.Outlined.RepeatOne
    PlayMode.Shuffle -> Icons.Outlined.Shuffle
}

@Composable
internal fun ModeMenu(player: DesktopPlayer) {
    var open by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    if (options) PlaybackOptions(player) { options = false }
    Box {
        ActionIcon(player.mode.icon, "播放模式 · " + player.mode.label) { open = true }
        DropdownMenu(open, { open = false }) {
            PlayMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(mode.label) },
                    leadingIcon = { Icon(mode.icon, null) },
                    trailingIcon = { if (player.mode == mode) Icon(Icons.Outlined.Check, "当前模式") },
                    onClick = { player.mode = mode; open = false },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("倍速与定时停止") },
                leadingIcon = { Icon(Icons.Outlined.Speed, null) },
                onClick = { open = false; options = true },
            )
        }
    }
}

@Composable
private fun TrackSummary(
    player: DesktopPlayer,
    wide: Boolean,
    showDetails: Boolean,
    onArtistClick: (Track) -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier,
) {
    val current = player.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip { Text(current?.let { "${it.title} · ${it.artist}" } ?: "选择一首歌曲") }
        },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        if (LocalAnimationsEnabled.current) {
            Crossfade(current, label = "track-summary") { track ->
                TrackLabel(track, wide, showDetails, player.trial, onArtistClick, onExpand)
            }
        } else {
            Box { TrackLabel(current, wide, showDetails, player.trial, onArtistClick, onExpand) }
        }
    }
}

@Composable
private fun TrackLabel(
    track: Track?,
    wide: Boolean,
    showDetails: Boolean,
    trial: Boolean,
    onArtistClick: (Track) -> Unit,
    onExpand: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Cover(
            track,
            Modifier.size(if (wide) 48.dp else 44.dp).clip(MaterialTheme.shapes.small)
                .clickable(enabled = track != null, onClickLabel = "展开播放器", onClick = onExpand),
        )
        if (showDetails) Column(Modifier.weight(1f)) {
            Text(
                track?.title ?: "尚未播放",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(
                    enabled = track != null,
                    onClickLabel = "展开播放器",
                    onClick = onExpand,
                ),
            )
            val artistText = when {
                track == null -> "选择一首歌曲"
                trial -> "试听 · ${track.artist}"
                else -> track.artist
            }
            val artistClickable = track != null && (track.artists.any { it.id > 0L } || track.id != null)
            Text(
                artistText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (artistClickable) {
                    Modifier.clickable(onClickLabel = "查看歌手") { onArtistClick(track) }
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
private fun Transport(player: DesktopPlayer) {
    val canSkip = player.queue.size > 1
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ActionIcon(Icons.Filled.SkipPrevious, "上一首", canSkip, player::previous)
        FilledIconButton(
            onClick = player::toggle,
            enabled = !player.loading,
            shape = CircleShape,
            modifier = Modifier.size(64.dp, 48.dp),
        ) {
            when {
                player.loading -> CircularProgressIndicator(
                    Modifier.size(24.dp).semantics { contentDescription = "正在加载音频" },
                    strokeWidth = 2.dp,
                )
                player.playing -> Icon(Icons.Filled.Pause, "暂停", Modifier.size(28.dp))
                else -> Icon(Icons.Filled.PlayArrow, "播放", Modifier.size(28.dp))
            }
        }
        ActionIcon(Icons.Filled.SkipNext, "下一首", canSkip, player::next)
    }
}

@Composable
private fun Timeline(player: DesktopPlayer, modifier: Modifier = Modifier) {
    val duration = player.durationMs
    val fraction = if (duration > 0) (player.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    var scrub by remember(player.current) { mutableStateOf<Float?>(null) }
    val slider = rememberSliderState(value = fraction)
    // Keep the preview under the pointer as the player clock advances. Seek once on release.
    SideEffect { slider.value = scrub ?: fraction }
    val elapsed = formatDuration(scrub?.let { (it * duration).roundToLong() } ?: player.positionMs)
    val total = formatDuration(duration)
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(elapsed, style = NocturnText.numeric, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            state = slider,
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                scrub?.let { player.seek((it * duration).roundToLong()) }
                scrub = null
            },
            enabled = player.active && duration > 0,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                contentDescription = "播放进度"
                stateDescription = "$elapsed / $total"
            },
        )
        Text(total, style = NocturnText.numeric, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Volume(player: DesktopPlayer, inline: Boolean, sliderWidth: Dp = 100.dp) {
    val icon = player.volumeIcon
    val label = if (player.muted) "取消静音" else "静音"
    val percent = volumePercent(player.volume, player.muted)
    if (inline) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ActionIcon(icon, label, onClick = player::toggleMute)
            VolumeSlider(player, Modifier.width(sliderWidth))
            Text(
                "$percent%",
                style = NocturnText.numeric,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 34.dp),
                textAlign = TextAlign.End,
            )
        }
    } else {
        var expanded by remember { mutableStateOf(false) }
        Box {
            ActionIcon(icon, "调节音量") { expanded = true }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ActionIcon(icon, label, onClick = player::toggleMute)
                    VolumeSlider(player, Modifier.width(152.dp))
                    Text(
                        "$percent%",
                        style = NocturnText.numeric,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp).widthIn(min = 34.dp),
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

internal val DesktopPlayer.volumeIcon: ImageVector get() = when {
    muted -> Icons.AutoMirrored.Outlined.VolumeOff
    volume < 0.5f -> Icons.AutoMirrored.Outlined.VolumeDown
    else -> Icons.AutoMirrored.Outlined.VolumeUp
}

@Composable
private fun VolumeSlider(player: DesktopPlayer, modifier: Modifier) {
    val level = if (player.muted) 0f else player.volume
    val slider = rememberSliderState(value = level)
    SideEffect { slider.value = level }
    Slider(
        state = slider,
        onValueChange = player::setVolume,
        modifier = modifier.heightIn(min = 48.dp).semantics {
            contentDescription = "音量"
            stateDescription = "${(level * 100).roundToInt()}%"
        },
    )
}
