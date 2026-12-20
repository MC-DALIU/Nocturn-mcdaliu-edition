package dev.nocturn.desktop

import dev.nocturn.localapi.client.AccountProfile
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

class LinuxSessionStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun sessionRoundTripsAcrossInstancesWithoutPlaintextOrKeepsAbsentAsNull() {
        val path = temporary.root.toPath().resolve("session.enc")
        val example = "synthetic-session-for-offline-test"

        assertNull(LinuxSessionStore(path).read())
        assertFalse(Files.exists(path))

        LinuxSessionStore(path).save(example)
        val raw = Files.readAllBytes(path)
        assertFalse(raw.decodeToString().contains(example))
        assertFalse(String(raw, Charsets.ISO_8859_1).contains(example))
        val key = path.resolveSibling("session.enc.key")
        assertTrue(Files.exists(key))
        assertEquals(32L, Files.size(key))

        // A fresh instance must decrypt what another instance saved.
        val reopened = LinuxSessionStore(path)
        assertEquals(example, reopened.read())
        reopened.save("$example-updated")
        assertEquals("$example-updated", LinuxSessionStore(path).read())

        reopened.clear()
        assertNull(LinuxSessionStore(path).read())
        assertFalse(Files.exists(path))
    }

    @Test
    fun musicRestoreAndLogoutUseEncryptedStore() = runBlocking {
        val path = temporary.root.toPath().resolve("session.enc")
        val example = "synthetic-session-for-offline-test"
        val store = LinuxSessionStore(path)
        store.save(example)
        val music = Music(store) { error("unexpected network") }
        assertFailsWith<IOException> { music.restore { throw IOException() } }
        assertEquals(example, store.read())
        assertTrue(music.restore { assertEquals(example, it); AccountProfile(42, "测试", null) })
        assertEquals(42L, music.profile?.id)
        assertTrue(music.logout())
        assertNull(store.read())
        store.save(example)
        assertFalse(music.restore { null })
        assertNull(store.read())
    }

    @Test
    fun corruptOrUndecryptableSessionThrowsInsteadOfReturningNull() {
        val path = temporary.root.toPath().resolve("session.enc")
        val store = LinuxSessionStore(path)
        store.save("synthetic-session")

        val encrypted = Files.readAllBytes(path)
        Files.write(path, ByteArray(4))
        assertFailsWith<IOException> { store.read() }

        // Flipping a ciphertext/tag byte must fail GCM authentication.
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0x01).toByte()
        Files.write(path, tampered)
        assertFailsWith<IOException> { store.read() }

        // A session without its key is unreadable and never silently discarded.
        Files.write(path, encrypted)
        Files.delete(path.resolveSibling("session.enc.key"))
        assertFailsWith<IOException> { store.read() }
    }

    @Test
    fun filesAndDirectoryAreOwnerOnlyWhenPosixPermissionsAreSupported() {
        assumeTrue(
            "POSIX permissions are not supported on this filesystem",
            "posix" in FileSystems.getDefault().supportedFileAttributeViews(),
        )
        val directory = temporary.root.toPath().resolve("data")
        val path = directory.resolve("session.enc")
        LinuxSessionStore(path).save("synthetic-session")

        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(path)))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(directory.resolve("session.enc.key"))))
        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(directory)))
    }

    @Test
    fun factorySelectsStoreForCurrentPlatform() {
        val path = temporary.root.toPath().resolve("session")
        val store = createSessionStore(path)
        if (isWindowsPlatform()) {
            assertTrue(store is WindowsSessionStore)
        } else {
            assertTrue(store is LinuxSessionStore)
        }
    }
}
