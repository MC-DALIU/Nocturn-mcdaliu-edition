package dev.nocturn.desktop

import dev.nocturn.localapi.client.AudioQuality
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

internal const val IMAGE_CACHE_LIMIT_MB = 64

/**
 * Persistent cache for downloaded remote audio. Entries are keyed by song id, trial/full
 * status and container extension; the least recently used entry is evicted when the configured
 * limit is exceeded. Local files never enter the cache; trial and full-song entries are separate.
 */
internal class AudioCache(
    private val directory: File,
    private val limitBytes: () -> Long,
) {
    fun lookup(
        track: Track,
        trial: Boolean,
        uri: URI,
        quality: AudioQuality = AudioQuality.Standard,
    ): File? {
        val id = track.id ?: return null
        val file = target(id, trial, uri, quality)
        if (!file.isFile || file.length() <= 0L) return null
        file.setLastModified(System.currentTimeMillis())
        return file
    }

    fun store(
        track: Track,
        trial: Boolean,
        uri: URI,
        source: File,
        quality: AudioQuality = AudioQuality.Standard,
    ): File? {
        val id = track.id ?: return null
        val target = target(id, trial, uri, quality)
        return try {
            directory.mkdirs()
            try {
                Files.move(
                    source.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            target.setLastModified(System.currentTimeMillis())
            enforceLimit()
            target.takeIf { it.isFile && it.length() > 0L }
        } catch (_: IOException) {
            null
        }
    }

    fun enforceLimit() {
        val limit = limitBytes().coerceAtLeast(0L)
        val files = directory.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.lastModified() }
            ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= limit) break
            val size = file.length()
            if (file.delete()) total -= size
        }
    }

    fun clear() {
        directory.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun target(id: Long, trial: Boolean, uri: URI, quality: AudioQuality): File {
        val extension = uri.path.substringAfterLast('.', "").lowercase(Locale.ROOT)
            .takeIf { it in setOf("mp3", "m4a", "flac", "aac", "wav") } ?: "mp3"
        val mode = if (trial) "trial" else "full"
        val qualitySuffix = if (quality == AudioQuality.Standard) "" else "-${quality.value}"
        return File(directory, "audio-$id-$mode$qualitySuffix.$extension")
    }
}
