package com.fortyfivestudios.spriteeditor.core.io

import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.LZMAInputStream
import org.tukaani.xz.LZMAOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * The ".lzma" (LZMA-alone) container used by Flash's ByteArray.compress(LZMA), so by .obd files:
 * 5 bytes of coder properties, the uncompressed size as a little-endian 64-bit value, then the stream.
 */
object Lzma {
    fun decompress(data: ByteArray): ByteArray = try {
        LZMAInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
    } catch (e: Exception) {
        throw FormatException("Falha ao descomprimir LZMA: ${e.message}")
    }

    fun compress(data: ByteArray): ByteArray {
        val options = LZMA2Options().apply {
            dictSize = 1 shl 21
            lc = 3
            lp = 0
            pb = 2
            niceLen = 128
        }
        val out = ByteArrayOutputStream()
        LZMAOutputStream(out, options, data.size.toLong()).use { it.write(data) }
        return out.toByteArray()
    }
}
