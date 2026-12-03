package com.fortyfivestudios.spriteeditor.core.io

import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/**
 * PNG without platform libraries, so :core runs the same on the JVM and on Android.
 * Reads 8-bit grayscale, RGB, palette, gray+alpha and RGBA, non-interlaced. Writes RGBA.
 */
object Png {
    private val SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

    fun encode(image: PixelImage): ByteArray {
        val w = image.width
        val raw = ByteArray((w * 4 + 1) * image.height)
        var o = 0
        for (y in 0 until image.height) {
            raw[o++] = 0 // filter: none
            for (x in 0 until w) {
                val p = image[x, y]
                raw[o++] = (p ushr 16).toByte()
                raw[o++] = (p ushr 8).toByte()
                raw[o++] = p.toByte()
                raw[o++] = (p ushr 24).toByte()
            }
        }
        val idat = ByteArrayOutputStream()
        DeflaterOutputStream(idat, Deflater(Deflater.BEST_COMPRESSION)).use { it.write(raw) }

        val out = ByteArrayOutputStream()
        out.write(SIGNATURE)
        val ihdr = ByteArrayOutputStream().apply {
            writeBe32(w); writeBe32(image.height)
            write(8); write(6); write(0); write(0); write(0)
        }
        out.chunk("IHDR", ihdr.toByteArray())
        out.chunk("IDAT", idat.toByteArray())
        out.chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    fun decode(data: ByteArray): PixelImage {
        if (data.size < 8 || !data.copyOfRange(0, 8).contentEquals(SIGNATURE)) throw FormatException("Não é um PNG")
        var pos = 8
        var width = 0; var height = 0; var depth = 0; var colorType = 0; var interlace = 0
        var palette = IntArray(0)
        var trns: ByteArray? = null
        val idat = ByteArrayOutputStream()
        while (pos + 8 <= data.size) {
            val len = be32(data, pos)
            val type = String(data, pos + 4, 4, Charsets.US_ASCII)
            val body = pos + 8
            if (len < 0 || body + len > data.size) throw FormatException("Chunk PNG truncado: $type")
            when (type) {
                "IHDR" -> {
                    width = be32(data, body); height = be32(data, body + 4)
                    depth = data[body + 8].toInt() and 0xFF; colorType = data[body + 9].toInt() and 0xFF
                    interlace = data[body + 12].toInt() and 0xFF
                }
                "PLTE" -> palette = IntArray(len / 3) { i ->
                    val r = data[body + i * 3].toInt() and 0xFF
                    val g = data[body + i * 3 + 1].toInt() and 0xFF
                    val b = data[body + i * 3 + 2].toInt() and 0xFF
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                "tRNS" -> trns = data.copyOfRange(body, body + len)
                "IDAT" -> idat.write(data, body, len)
                "IEND" -> break
            }
            pos = body + len + 4
        }
        if (width <= 0 || height <= 0) throw FormatException("PNG sem IHDR válido")
        if (depth != 8) throw FormatException("PNG com $depth bits por canal não é suportado")
        if (interlace != 0) throw FormatException("PNG entrelaçado não é suportado")
        val channels = when (colorType) { 0 -> 1; 2 -> 3; 3 -> 1; 4 -> 2; 6 -> 4; else -> throw FormatException("Tipo de cor PNG $colorType não suportado") }

        val stride = width * channels
        val raw = inflate(idat.toByteArray(), (stride + 1) * height)
        val prev = ByteArray(stride)
        val line = ByteArray(stride)
        val image = PixelImage(width, height)
        for (y in 0 until height) {
            val filter = raw[y * (stride + 1)].toInt() and 0xFF
            System.arraycopy(raw, y * (stride + 1) + 1, line, 0, stride)
            unfilter(filter, line, prev, channels)
            for (x in 0 until width) {
                val i = x * channels
                fun c(k: Int) = line[i + k].toInt() and 0xFF
                image[x, y] = when (colorType) {
                    0 -> { val v = c(0); val a = if (trns != null && trns.size >= 2 && (((trns[0].toInt() and 0xFF) shl 8) or (trns[1].toInt() and 0xFF)) == v) 0 else 255; argb(a, v, v, v) }
                    2 -> argb(255, c(0), c(1), c(2))
                    3 -> { val idx = c(0); val rgb = palette.getOrElse(idx) { 0 }; val a = trns?.getOrNull(idx)?.toInt()?.and(0xFF) ?: 255; (a shl 24) or (rgb and 0xFFFFFF) }
                    4 -> argb(c(1), c(0), c(0), c(0))
                    else -> argb(c(3), c(0), c(1), c(2))
                }
            }
            System.arraycopy(line, 0, prev, 0, stride)
        }
        return image
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun unfilter(filter: Int, line: ByteArray, prev: ByteArray, bpp: Int) {
        for (i in line.indices) {
            val a = if (i >= bpp) line[i - bpp].toInt() and 0xFF else 0
            val b = prev[i].toInt() and 0xFF
            val c = if (i >= bpp) prev[i - bpp].toInt() and 0xFF else 0
            val x = line[i].toInt() and 0xFF
            line[i] = when (filter) {
                0 -> x
                1 -> x + a
                2 -> x + b
                3 -> x + (a + b) / 2
                4 -> x + paeth(a, b, c)
                else -> throw FormatException("Filtro PNG inválido $filter")
            }.toByte()
        }
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a); val pb = kotlin.math.abs(p - b); val pc = kotlin.math.abs(p - c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }

    private fun inflate(data: ByteArray, expected: Int): ByteArray {
        val inflater = Inflater()
        inflater.setInput(data)
        val out = ByteArray(expected)
        var n = 0
        while (n < expected && !inflater.finished()) {
            val r = inflater.inflate(out, n, expected - n)
            if (r == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            n += r
        }
        inflater.end()
        if (n != expected) throw FormatException("Dados PNG incompletos")
        return out
    }

    private fun be32(b: ByteArray, at: Int) =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun ByteArrayOutputStream.writeBe32(v: Int) {
        write(v ushr 24); write(v ushr 16); write(v ushr 8); write(v)
    }

    private fun ByteArrayOutputStream.chunk(type: String, body: ByteArray) {
        writeBe32(body.size)
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        write(typeBytes); write(body)
        val crc = CRC32().apply { update(typeBytes); update(body) }
        writeBe32(crc.value.toInt())
    }
}
