@file:OptIn(ExperimentalMaterial3Api::class)

package dev.nocturn.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.text.style.TextOverflow
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
internal fun ActionIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Icon(icon, label)
        }
    }
}

@Composable
internal fun Cover(track: Track?, modifier: Modifier, pixels: Int = 360) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.clip(MaterialTheme.shapes.extraSmall).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.MusicNote, null, Modifier.fillMaxSize(0.52f), tint = colors.primary)
        track?.cover?.let { url ->
            AsyncImage(
                model = url + (if ('?' in url) "&" else "?") + "param=${pixels}y$pixels",
                contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
internal fun AccountAvatar(
    avatarUrl: String?,
    nickname: String?,
    size: Dp,
    fallbackTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val colors = MaterialTheme.colorScheme
    val pixels = (size.value * 2).toInt().coerceAtLeast(64)
    val url = avatarUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
        val secure = if (raw.startsWith("http://")) "https://" + raw.removePrefix("http://") else raw
        secure + (if ('?' in secure) "&" else "?") + "param=${pixels}y$pixels"
    }
    Box(
        Modifier.size(size).clip(CircleShape).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.AccountCircle, null, Modifier.fillMaxSize(0.8f), tint = fallbackTint)
        url?.let {
            AsyncImage(
                model = it,
                contentDescription = nickname?.let { name -> "$name 的头像" },
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
internal fun DesktopSidebar(ui: DesktopState, expanded: Boolean, expandable: Boolean, roomy: Boolean, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.width(if (expanded) 212.dp else 76.dp).fillMaxHeight()
            .background(colors.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.heightIn(min = if (roomy) 60.dp else 52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (expanded || !expandable) {
                Image(
                    painterResource("logo.png"),
                    null,
                    Modifier.size(36.dp).clip(MaterialTheme.shapes.small),
                )
            }
            if (expanded) Text(
                "Nocturn",
                Modifier.weight(1f).padding(start = 10.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (expandable) ActionIcon(
                if (expanded) Icons.AutoMirrored.Outlined.MenuOpen else Icons.Outlined.Menu,
                if (expanded) "收起侧栏" else "展开侧栏", onClick = toggle,
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Destination.entries.filterNot { it == Destination.Settings }.forEach { item ->
                if (item == Destination.Liked) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                }
                val active = item == ui.selected
                if (expanded) {
                    NavigationDrawerItem(
                        label = { Text(item.label) }, selected = active, onClick = { ui.navigate(item) },
                        icon = { Icon(item.icon, null) }, shape = RoundedCornerShape(50),
                        modifier = if (roomy) Modifier.heightIn(min = 48.dp) else Modifier.height(48.dp),
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = colors.primary.copy(alpha = 0.17f),
                            selectedIconColor = colors.primary, selectedTextColor = colors.primary,
                            unselectedContainerColor = Color.Transparent,
                        ),
                    )
                } else {
                    NavigationRailItem(
                        selected = active, onClick = { ui.navigate(item) },
                        icon = { Icon(item.icon, item.label) },
                        label = {
                            Text(when (item) {
                                Destination.Queue -> "队列"
                                Destination.Liked -> "喜欢"
                                else -> item.label.take(2)
                            })
                        },
                    )
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = if (roomy) 10.dp else 3.dp))
        if (expanded) Row {
            ActionIcon(Icons.Outlined.FolderOpen, "打开音乐  Ctrl+O", onClick = { ui.openFiles() })
            ThemeAction(ui)
            ActionIcon(Icons.Outlined.Settings, "设置") { ui.navigate(Destination.Settings) }
        }
        val name = ui.music.profile?.nickname
        if (expanded) {
            Surface(onClick = { if (name == null) ui.login = true else ui.navigate(Destination.Mine) },
                shape = CircleShape, color = colors.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(if (roomy) 12.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AccountAvatar(ui.music.profile?.avatarUrl, ui.music.profile?.nickname, 32.dp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(name ?: "未登录", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(if (name == null) "扫码登录" else "查看我的音乐", color = colors.primary,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else ThemeAction(ui)
    }
}

@Composable
private fun ThemeAction(ui: DesktopState) {
    val data = ui.library.data
    ActionIcon(if (data.dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, "切换明暗主题") {
        ui.library.save(data.copy(dark = !data.dark))
    }
}

@Composable
internal fun TopBar(ui: DesktopState) {
    val item = ui.playlist
    val album = ui.albumId != null
    val artist = ui.artistId != null
    val searching = ui.selected == Destination.Search && item == null && !artist && !album
    val home = ui.selected == Destination.Home && item == null && !artist && !album
    val manager = androidx.compose.ui.platform.LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 58.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (item != null || artist || album) ActionIcon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") { ui.back() }
        if (searching) {
            fun submit() {
                manager.clearFocus()
                ui.search(ui.query)
            }
            TextField(
                value = ui.query, onValueChange = { ui.query = it.take(200) },
                modifier = Modifier.weight(1f).focusRequester(ui.focus).onFocusChanged { ui.editing = it.isFocused }
                    .semantics { contentDescription = "搜索歌曲、歌单、专辑或歌手" },
                singleLine = true, shape = CircleShape,
                placeholder = { Text("搜索歌曲、歌单、专辑或歌手") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    if (ui.query.isNotEmpty()) ActionIcon(Icons.Outlined.Close, "清空搜索") {
                        ui.query = ""
                        ui.submitted = ""
                        ui.results.clear()
                        ui.focus.requestFocus()
                    }
                },
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )
            Spacer(Modifier.width(8.dp))
            Button(::submit, enabled = ui.query.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("搜索") }
            LaunchedEffect(ui.searchFocus) { if (ui.submitted.isEmpty() || ui.searchFocus > 0) ui.focus.requestFocus() }
            DisposableEffect(Unit) { onDispose { ui.editing = false } }
        } else {
            val time = LocalDateTime.now()
            val greeting = when (time.hour) {
                in 5..10 -> "早上好"
                in 11..13 -> "中午好"
                in 14..17 -> "下午好"
                in 18..23 -> "晚上好"
                else -> "夜更深了"
            }
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        album -> ui.albumDetail?.name ?: "专辑"
                        artist -> ui.artistDetail?.name ?: "歌手"
                        item != null -> item.name
                        home -> greeting
                        else -> ui.selected.label
                    },
                    style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = when {
                    album -> "专辑"
                    artist -> "歌手"
                    home -> time.format(DateTimeFormatter.ofPattern("M月d日 · E", Locale.CHINA))
                    item != null -> item.subtitle
                    ui.selected == Destination.Mine -> "账号、收藏与播放偏好"
                    ui.selected == Destination.Settings -> "关于、渲染与播放偏好"
                    else -> ui.tracks.size.toString() + " 首"
                }
                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (home) {
                Surface(
                    onClick = {
                        ui.navigate(Destination.Search)
                        ui.searchFocus++
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.width(340.dp).height(48.dp),
                ) {
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "搜索歌曲、歌单、专辑或歌手",
                            Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                        Text("Ctrl F", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(4.dp))
            }
            ActionIcon(Icons.Outlined.OpenInFull, "最大化 / 还原窗口") { ui.toggleMaximize() }
            if (home || item != null || artist || album) ActionIcon(Icons.Outlined.Refresh, "刷新  F5", onClick = ui::refresh)
            if (!home) ActionIcon(Icons.Outlined.Search, "搜索音乐  Ctrl+F") { ui.navigate(Destination.Search) }
            if (ui.selected == Destination.Mine) ActionIcon(Icons.Outlined.Keyboard, "快捷键") { ui.help = true }
        }
    }
}

@Composable
internal fun ShortcutDialog(dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("键盘快捷键") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((label, shortcut) in listOf(
                    "切换侧栏页面" to "Ctrl + 1 – 4", "搜索" to "Ctrl + F", "打开音乐" to "Ctrl + O",
                    "刷新" to "F5 / Ctrl + R", "播放或暂停" to "空格", "上一首或下一首" to "Ctrl + ← / →",
                    "快退或快进 5 秒" to "← / →", "快退或快进 30 秒" to "Shift + ← / →",
                    "静音或恢复" to "Ctrl + M", "返回或退出输入" to "Esc",
                )) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(label, Modifier.weight(1f))
                        Text(shortcut, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text("关闭") } },
    )
}
