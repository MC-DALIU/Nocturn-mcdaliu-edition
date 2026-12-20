package dev.nocturn.desktop

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class NocturnPathsTest {
    @Test
    fun dataRootFollowsPlatformConventions() {
        assertEquals(
            Path.of("/data", "nocturn"),
            nocturnDataRoot(osName = "Linux", env = mapOf("XDG_DATA_HOME" to "/data"), userHome = "/home/u"),
        )
        assertEquals(
            Path.of("/home/u", ".local", "share", "nocturn"),
            nocturnDataRoot(osName = "Linux", env = emptyMap(), userHome = "/home/u"),
        )
        assertEquals(
            Path.of("C:/Users/u/AppData/Local", "Nocturn"),
            nocturnDataRoot(
                osName = "Windows 11",
                env = mapOf("LOCALAPPDATA" to "C:/Users/u/AppData/Local"),
                userHome = "C:/Users/u",
            ),
        )
        assertEquals(
            Path.of("C:/Users/u", "Nocturn"),
            nocturnDataRoot(osName = "Windows 11", env = emptyMap(), userHome = "C:/Users/u"),
        )
    }

    @Test
    fun nodeBinaryNameIsPlatformSpecific() {
        assertEquals("node.exe", nodeBinaryName("Windows 11"))
        assertEquals("node", nodeBinaryName("Linux"))
        assertEquals("node", nodeBinaryName("Darwin"))
    }

    @Test
    fun jpackageImageRootMatchesPlatformLayout() {
        assertEquals(
            Path.of("/apps", "Nocturn"),
            jpackageImageDir("/apps/Nocturn/Nocturn.exe", "Windows 11"),
        )
        assertEquals(
            Path.of("/apps", "Nocturn"),
            jpackageImageDir("/apps/Nocturn/bin/Nocturn", "Linux"),
        )
        assertEquals(null, jpackageImageDir(null, "Linux"))
    }
}
