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
}
