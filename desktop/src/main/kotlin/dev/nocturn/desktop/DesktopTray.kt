package dev.nocturn.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.rememberTrayState

private val trayMusicIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "NocturnTray",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(
            "M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z",
        ).toNodes(),
        fill = SolidColor(Color(0xFFFFB4A8)),
    ).build()
}

/**
 * Taskbar tray icon. The main window is hidden rather than closed while the app keeps playing;
 * these menu items mirror the player's current state and control it without restoring the window.
 */
@Composable
internal fun ApplicationScope.DesktopTray(ui: DesktopState, onShowWindow: () -> Unit) {
    if (isLinuxPlatform()) {
        LinuxTrayBridge(ui, onShowWindow) { exitApplication() }
        return
    }
    val player = ui.player
    val current = player.current
    val trayState = rememberTrayState()
    val quit = { exitApplication() }
    Tray(
        icon = rememberVectorPainter(trayMusicIcon),
        state = trayState,
        tooltip = current?.let { "Nocturn · ${it.title}" } ?: "Nocturn",
        onAction = onShowWindow,
        menu = {
            Item(current?.let { "${it.title} — ${it.artist}" } ?: "尚未播放", enabled = false) {}
            Separator()
            Item("上一首", enabled = player.queue.size > 1, onClick = player::previous)
            Item(
                if (player.playing) "暂停" else "播放",
                enabled = !player.loading,
                onClick = player::toggle,
            )
            Item("下一首", enabled = player.queue.size > 1, onClick = player::next)
            Item(
                text = if (current != null && ui.liked(current)) "取消喜欢" else "喜欢",
                enabled = current != null,
                onClick = { current?.let(ui::like) },
            )
            Separator()
            Item("显示主窗口", onClick = onShowWindow)
            Item("退出 Nocturn", onClick = quit)
        },
    )
}
