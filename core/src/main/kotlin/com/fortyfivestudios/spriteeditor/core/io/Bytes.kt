package com.fortyfivestudios.spriteeditor.core.io

import java.io.ByteArrayOutputStream

class FormatException(message: String) : Exception(message)

/** Little-endian reader over a byte array. */
class LeReader(val bytes: ByteArray, var position: Int = 0) {
    val remaining get() = bytes.size - position

    private fun need(n: Int) {
        if (remaining < n) throw FormatException("Fim inesperado dos dados na posição $position (faltam ${n - remaining} bytes)")
    }

    fun u8(): Int { need(1); return bytes[position++].toInt() and 0xFF }
    fun i8(): Int { need(1); return bytes[position++].toInt() }
    fun u16(): Int { need(2); val v = (bytes[position].toInt() and 0xFF) or ((bytes[position + 1].toInt() and 0xFF) shl 8); position += 2; return v }
    fun i16(): Int = u16().toShort().toInt()
    fun i32(): Int { need(4); var v = 0; for (i in 0 until 4) v = v or ((bytes[position + i].toInt() and 0xFF) shl (8 * i)); position += 4; return v }
    fun u32(): Long = i32().toLong() and 0xFFFFFFFFL
    fun bytes(n: Int): ByteArray { need(n); val out = bytes.copyOfRange(position, position + n); position += n; return out }
    fun skip(n: Int) { need(n); position += n }
}

/** Little-endian writer. */
class LeWriter {
    private val out = ByteArrayOutputStream()
    val size get() = out.size()

    fun u8(v: Int) = apply { out.write(v and 0xFF) }
    fun u16(v: Int) = apply { out.write(v and 0xFF); out.write((v ushr 8) and 0xFF) }
    fun i32(v: Int) = apply { for (i in 0 until 4) out.write((v ushr (8 * i)) and 0xFF) }
    fun u32(v: Long) = i32(v.toInt())
    fun bytes(b: ByteArray) = apply { out.write(b) }
    fun zeros(n: Int) = apply { repeat(n) { out.write(0) } }
    fun toByteArray(): ByteArray = out.toByteArray()
}

/** Overwrites a little-endian 32-bit value in place. */
fun ByteArray.putI32(at: Int, v: Int) {
    for (i in 0 until 4) this[at + i] = (v ushr (8 * i)).toByte()
}
