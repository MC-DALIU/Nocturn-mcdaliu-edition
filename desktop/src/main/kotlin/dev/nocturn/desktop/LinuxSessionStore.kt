package dev.nocturn.desktop

import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM session store for Linux and other POSIX platforms.
 *
 * The value is encrypted with a random 32-byte key kept in a sibling `<file>.key` file, so it
 * works headless without a keyring daemon. Both files are written atomically through a temp file
 * and restricted to owner-only access (0600, directory 0700) where POSIX permissions exist.
 *
 * [read] returns `null` when the session file is absent. A corrupt or unreadable session file,
 * a missing key file or a failed authentication tag throws [IOException] rather than discarding
 * the login silently.
 */
internal class LinuxSessionStore(file: Path) : SessionStore {
    private val file = file.toAbsolutePath().normalize()
    private val keyFile = this.file.resolveSibling(this.file.fileName.toString() + ".key")
    private val random = SecureRandom()

    override fun save(value: String) {
        val key = loadOrCreateKey()
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val plaintext = value.encodeToByteArray()
        val ciphertext = try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, KEY_ALGORITHM), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(plaintext)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to encrypt session", error)
        } finally {
            plaintext.fill(0)
            key.fill(0)
        }
        ensureDirectory()
        val temp = Files.createTempFile(file.parent, "session-", ".tmp")
        try {
            setPermissions(temp, FILE_PERMISSIONS)
            Files.write(temp, iv + ciphertext)
            Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    override fun read(): String? {
        if (Files.notExists(file)) return null
        val bytes = Files.readAllBytes(file)
        if (bytes.size < IV_BYTES + TAG_BYTES) throw IOException("Corrupt session file: $file")
        val key = readKey() ?: throw IOException("Missing session key: $keyFile")
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, KEY_ALGORITHM), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            val plaintext = cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
            try {
                plaintext.decodeToString()
            } finally {
                plaintext.fill(0)
            }
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt session", error)
        } finally {
            key.fill(0)
        }
    }

    override fun clear() {
        Files.deleteIfExists(file)
    }

    /** Returns the raw key, or `null` when no key file exists yet. */
    private fun readKey(): ByteArray? {
        if (Files.notExists(keyFile)) return null
        val bytes = Files.readAllBytes(keyFile)
        if (bytes.size != KEY_BYTES) throw IOException("Corrupt session key: $keyFile")
        return bytes
    }

    private fun loadOrCreateKey(): ByteArray {
        readKey()?.let { return it }
        val generated = ByteArray(KEY_BYTES).also(random::nextBytes)
        ensureDirectory()
        val temp = Files.createTempFile(file.parent, "session-key-", ".tmp")
        try {
            setPermissions(temp, FILE_PERMISSIONS)
            Files.write(temp, generated)
            try {
                Files.move(temp, keyFile, ATOMIC_MOVE)
            } catch (_: FileAlreadyExistsException) {
                // Another process created the key first; readKey() below returns that key.
            }
        } finally {
            Files.deleteIfExists(temp)
            generated.fill(0)
        }
        return readKey() ?: throw IOException("Unable to create session key: $keyFile")
    }

    private fun ensureDirectory() {
        val parent = file.parent ?: return
        if (!Files.isDirectory(parent)) Files.createDirectories(parent)
        if (POSIX) Files.setPosixFilePermissions(parent, DIRECTORY_PERMISSIONS)
    }

    private fun setPermissions(path: Path, permissions: Set<PosixFilePermission>) {
        if (POSIX) Files.setPosixFilePermissions(path, permissions)
    }

    private companion object {
        const val KEY_ALGORITHM = "AES"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BYTES = 32
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val TAG_BYTES = TAG_BITS / 8

        val POSIX = "posix" in FileSystems.getDefault().supportedFileAttributeViews()
        val FILE_PERMISSIONS = PosixFilePermissions.fromString("rw-------")
        val DIRECTORY_PERMISSIONS = PosixFilePermissions.fromString("rwx------")
    }
}
