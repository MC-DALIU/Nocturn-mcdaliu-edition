@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.nocturn.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
internal fun SettingsScreen(ui: DesktopState) {
    val data = ui.library.data
    val profile = ui.music.profile
    var showPlaybackOptions by remember { mutableStateOf(false) }
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var cacheRevision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(cacheRevision) {
        cacheBytes = withContext(Dispatchers.IO) { directoryBytes(File(ui.dataDir, "cache")) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
    ) {
        SettingsSection("渲染")
        SettingsCard {
            Text("渲染模式", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "默认使用 OpenGL 加速动画；XFCE 环境默认软件渲染，避免 GLX 不可用时启动报错。软件渲染更省内存但会自动禁用动画效果。修改后需重启应用生效，环境变量 SKIKO_RENDER_API 优先。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = data.renderMode == RENDER_MODE_SOFTWARE,
                    onClick = {
                        ui.library.save(data.copy(renderMode = RENDER_MODE_SOFTWARE, renderModeExplicit = true))
                        ui.notify("渲染模式将在下次启动时生效")
                    },
                    label = { Text("软件渲染") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = data.renderMode == RENDER_MODE_OPENGL,
                    onClick = {
                        ui.library.save(data.copy(renderMode = RENDER_MODE_OPENGL, renderModeExplicit = true))
                        ui.notify("渲染模式将在下次启动时生效")
                    },
                    label = { Text("OpenGL 加速") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }

        SettingsSection("播放与缓存")
        SettingsCard {
            Text("播放设置", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "调整当前播放速度或设置定时停止。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showPlaybackOptions = true },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("打开播放设置") }
        }
        Spacer(Modifier.height(10.dp))
        SettingsCard {
            Text("缓存", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "缓存占用：${cacheBytes?.let(::formatCacheSize) ?: "计算中…"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text("缓存上限", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (limit in listOf(256, 512, 1024, 2048, 4096)) {
                    FilterChip(
                        selected = data.cacheLimitMb == limit,
                        onClick = { ui.setCacheLimitMb(limit) },
                        label = { Text(if (limit >= 1024) "${limit / 1024} GB" else "$limit MB") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { ui.clearCache() } }
                        cacheRevision++
                        ui.notify("缓存已清除")
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("清除缓存") }
            Spacer(Modifier.height(8.dp))
            Text(
                "在线歌曲会缓存到数据目录，超过上限时按最近使用时间淘汰最早的条目；单曲下载上限 128 MiB。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (data.freeListenEntryUnlocked && (profile?.vipLevel ?: 0) <= 0) {
            SettingsSection("账号权益")
            SettingsCard {
                Text("免费听时长", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                val remaining = ui.freeListenRights?.remainingMs ?: 0L
                Text(
                    if (remaining > 0) "当前剩余 ${formatDuration(remaining)}" else "通过网易云免费听权益领取可听时长",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = ui::openFreeListenDialog,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("打开免费听") }
            }
        }

        SettingsSection("关于")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource("logo.png"),
                    contentDescription = "$APP_DISPLAY_NAME Logo",
                    modifier = Modifier.size(88.dp).clip(MaterialTheme.shapes.large)
                        .clickable { ui.onAboutLogoTap() },
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(APP_DISPLAY_NAME, style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(4.dp))
                    Text("版本 ${appVersion()}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("开源第三方客户端 · MIT License", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "基于 XSong1205/Nocturn 的 Linux 桌面分支，使用 Compose Desktop、JavaFX Media 与 LocalAPI。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedButton(
                    onClick = { runCatching { uriHandler.openUri(APP_REPOSITORY_URL) } },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("GitHub 仓库") }
                OutlinedButton(
                    onClick = { runCatching { uriHandler.openUri(APP_UPSTREAM_URL) } },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("上游项目") }
                OutlinedButton(
                    onClick = { runCatching { uriHandler.openUri("$APP_REPOSITORY_URL/blob/main/LICENSE") } },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("许可证") }
            }
        }
    }

    if (showPlaybackOptions) PlaybackOptions(ui.player) { showPlaybackOptions = false }
}

@Composable
private fun SettingsSection(title: String) {
    Text(
        text = title,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

private fun directoryBytes(directory: File): Long {
    if (!directory.exists()) return 0L
    return directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

private fun formatCacheSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024L -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
