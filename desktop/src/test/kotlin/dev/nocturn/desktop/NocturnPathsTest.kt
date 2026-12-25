package dev.nocturn.desktop

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NocturnPathsTest {
    @Test
    fun dataRootFollowsXdgConventions() {
        assertEquals(
            Path.of("/data", "nocturn"),
            nocturnDataRoot(env = mapOf("XDG_DATA_HOME" to "/data"), userHome = "/home/u"),
        )
        assertEquals(
            Path.of("/home/u", ".local", "share", "nocturn"),
            nocturnDataRoot(env = emptyMap(), userHome = "/home/u"),
        )
    }

    @Test
    fun nodeBinaryIsTheLinuxExecutable() {
        assertEquals("node", nodeBinaryName())
    }

    @Test
    fun jpackageImageRootMatchesLinuxLayout() {
        assertEquals(
            Path.of("/apps", "Nocturn"),
            jpackageImageDir("/apps/Nocturn/bin/Nocturn"),
        )
        assertEquals(null, jpackageImageDir(null))
    }

    @Test
    fun softwareRenderingIsDetectedFromPreferenceOrEnvironment() {
        assertFalse(isSoftwareRendering(env = emptyMap(), property = "OPENGL"))
        assertTrue(isSoftwareRendering(env = emptyMap(), property = "SOFTWARE"))
        assertTrue(isSoftwareRendering(env = mapOf("SKIKO_RENDER_API" to "SOFTWARE_FAST"), property = "OPENGL"))
        assertFalse(isSoftwareRendering(env = mapOf("SKIKO_RENDER_API" to "OPENGL"), property = "SOFTWARE"))
    }

    @Test
    fun xfceDefaultsToSoftwareRendering() {
        assertEquals(RENDER_MODE_SOFTWARE, defaultRenderMode(mapOf("XDG_CURRENT_DESKTOP" to "XFCE"), hasOpenGL = true))
        assertEquals(RENDER_MODE_OPENGL, defaultRenderMode(emptyMap(), hasOpenGL = true))
        assertEquals(RENDER_MODE_SOFTWARE, defaultRenderMode(emptyMap(), hasOpenGL = false))
    }

    @Test
    fun initialWindowFitsAvailableScreenEvenAtHighScale() {
        val small = initialWindowDimensions(screenWidth = 1280, screenHeight = 720, uiScale = 2f)
        assertTrue(small.width <= 1248)
        assertTrue(small.height <= 624)
        assertTrue(small.minWidth <= small.width)
        assertTrue(small.minHeight <= small.height)

        val large = initialWindowDimensions(screenWidth = 3840, screenHeight = 2160, uiScale = 1f)
        assertEquals(1240, large.width)
        assertEquals(780, large.height)
    }

    @Test
    fun openGlDetectionUsesGlxInfoThenDriFallback() {
        assertTrue(detectOpenGLSupport({ "OpenGL version string: 4.6" }, { false }))
        assertFalse(detectOpenGLSupport({ "Error: unable to open display" }, { true }))
        assertTrue(detectOpenGLSupport({ null }, { true }))
        assertFalse(detectOpenGLSupport({ null }, { false }))
    }
}
