package dev.nocturn.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopTrayTest {
    private val playing = TrayMenuSnapshot(
        title = "成尘",
        artist = "江晨",
        playing = true,
        loading = false,
        canSkip = true,
        hasTrack = true,
        liked = true,
    )

    @Test
    fun menuReflectsCurrentTrackAndPlaybackState() {
        val items = trayMenuItems(playing)
        assertEquals("成尘 — 江晨", items.first { it.id == 1 }.label)
        assertFalse(items.first { it.id == 1 }.enabled)
        assertEquals("暂停", items.first { it.id == 4 }.label)
        assertEquals("取消喜欢", items.first { it.id == 6 }.label)
        assertTrue(items.first { it.id == 3 }.enabled)
        assertTrue(items.first { it.id == 6 }.enabled)
        assertEquals("$APP_DISPLAY_NAME · 成尘", trayTitle(playing))
    }

    @Test
    fun emptyPlayerDisablesTrackActions() {
        val items = trayMenuItems(TrayMenuSnapshot(null, null, false, false, false, false, false))
        assertEquals("尚未播放", items.first { it.id == 1 }.label)
        assertEquals("播放", items.first { it.id == 4 }.label)
        assertFalse(items.first { it.id == 3 }.enabled)
        assertFalse(items.first { it.id == 5 }.enabled)
        assertFalse(items.first { it.id == 6 }.enabled)
        assertEquals(APP_DISPLAY_NAME, trayTitle(TrayMenuSnapshot(null, null, false, false, false, false, false)))
    }
}
