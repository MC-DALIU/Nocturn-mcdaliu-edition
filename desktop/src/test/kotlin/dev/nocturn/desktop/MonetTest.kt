package dev.nocturn.desktop

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertNotNull

class MonetTest {
    @Test
    fun extractsMonetSeedFromCoverAndDerivesSurface() {
        val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        graphics.color = Color(220, 40, 90)
        graphics.fillRect(0, 0, image.width, image.height)
        graphics.dispose()

        val seed = assertNotNull(extractDominantSeedColor(image))
        val dark = derivePlayerBackgroundColor(seed, dark = true)
        val light = derivePlayerBackgroundColor(seed, dark = false)
        assertNotNull(dark)
        assertNotNull(light)
    }
}
