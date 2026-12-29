package dev.nocturn.desktop

import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals

class AudioFileSuffixTest {
    @Test
    fun `preserves supported lossless and lossy container suffixes`() {
        assertEquals(".mp3", audioFileSuffix(URI("https://example.invalid/a.mp3")))
        assertEquals(".m4a", audioFileSuffix(URI("https://example.invalid/a.m4a")))
        assertEquals(".flac", audioFileSuffix(URI("https://example.invalid/a.FLAC?x=1")))
        assertEquals(".aac", audioFileSuffix(URI("https://example.invalid/a.aac")))
        assertEquals(".mp3", audioFileSuffix(URI("https://example.invalid/a")))
    }
}
