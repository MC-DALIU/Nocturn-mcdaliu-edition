package dev.nocturn.desktop

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class SettingsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun fiveLogoTapsUnlockAndOpenFreeListenDialog() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val library = LibraryStore(File(temporary.root, "library.json")) { error("library write failed") }
        val ui = DesktopState(scope, Music { error("unexpected network") }, library) {}
        try {
            repeat(4) {
                ui.onAboutLogoTap()
                assertFalse(ui.library.data.freeListenEntryUnlocked)
                assertFalse(ui.showFreeListenDialog)
            }
            ui.onAboutLogoTap()
            assertTrue(ui.library.data.freeListenEntryUnlocked)
            assertTrue(ui.showFreeListenDialog)
            ui.onAboutLogoTap()
            assertTrue(ui.library.data.freeListenEntryUnlocked)
        } finally {
            ui.player.close()
            scope.cancel()
            library.close()
        }
    }
}
