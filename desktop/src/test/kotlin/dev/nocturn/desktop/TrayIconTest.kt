package dev.nocturn.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TrayIconTest {
    @Test
    fun bundledLogoProvidesWindowAndTrayIconData() {
        val image = assertNotNull(AppIconResources.load())
        assertEquals(256, image.width)
        assertEquals(256, image.height)

        val pixmaps = AppIconResources.trayPixmaps()
        assertEquals(listOf(32, 64, 128), pixmaps.map { it.width })
        assertTrue(pixmaps.all { it.width == it.height })
        assertTrue(pixmaps.all { it.data.size == it.width * it.height * 4 })
    }
}
