package dev.nocturn.desktop

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.annotations.Position

/** A StatusNotifierItem IconPixmap entry: width, height, ARGB32 bytes in network order. */
internal class SnIconPixmap(
    @field:Position(0) val width: Int,
    @field:Position(1) val height: Int,
    @field:Position(2) val data: ByteArray,
) : Struct()

internal object AppIconResources {
    fun load(): BufferedImage? = runCatching {
        AppIconResources::class.java.getResourceAsStream("/logo.png")?.use(ImageIO::read)
    }.getOrNull()

    fun trayPixmaps(): Array<SnIconPixmap> {
        val source = load() ?: return emptyArray()
        return intArrayOf(32, 64, 128).map { size ->
            val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
                graphics.drawImage(source, 0, 0, size, size, null)
            } finally {
                graphics.dispose()
            }
            val bytes = ByteArray(size * size * 4)
            var offset = 0
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val argb = image.getRGB(x, y)
                    bytes[offset++] = ((argb ushr 24) and 0xff).toByte()
                    bytes[offset++] = ((argb ushr 16) and 0xff).toByte()
                    bytes[offset++] = ((argb ushr 8) and 0xff).toByte()
                    bytes[offset++] = (argb and 0xff).toByte()
                }
            }
            SnIconPixmap(size, size, bytes)
        }.toTypedArray()
    }
}
