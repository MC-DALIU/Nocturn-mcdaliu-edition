package dev.nocturn.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Publishes the desktop player on the Linux session bus as org.mpris.MediaPlayer2.Nocturn.
 *
 * This is a no-op on non-Linux hosts. On Linux a missing session bus, a missing optional dbus-java
 * runtime class, or another process owning the bus name all leave the app running untouched.
 */
@Composable
internal fun MprisBridge(player: DesktopPlayer, onRaise: () -> Unit) {
    if (!isLinuxPlatform()) return
    val service = remember(player) { MprisService(player, onRaise) }
    DisposableEffect(service) {
        onDispose { service.close() }
    }
    LaunchedEffect(service) {
        val started = withContext(Dispatchers.IO) { service.start() }
        if (!started) return@LaunchedEffect
        snapshotFlow { player.mprisState() }.collect { service.publish(it) }
    }
}
