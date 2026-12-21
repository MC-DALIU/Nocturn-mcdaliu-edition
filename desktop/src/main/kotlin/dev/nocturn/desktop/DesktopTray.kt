package dev.nocturn.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.ApplicationScope

/**
 * Taskbar tray icon. The main window is hidden rather than closed while the app keeps playing;
 * these menu items mirror the player's current state and control it without restoring the window.
 */
@Composable
internal fun ApplicationScope.DesktopTray(ui: DesktopState, onShowWindow: () -> Unit) {
    LinuxTrayBridge(ui, onShowWindow) {
        scheduleForcedExit()
        exitApplication()
    }
}
