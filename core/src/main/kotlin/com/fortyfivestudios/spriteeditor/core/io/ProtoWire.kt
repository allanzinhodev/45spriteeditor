package com.fortyfivestudios.spriteeditor.core.io

import com.fortyfivestudios.spriteeditor.core.model.RawField
import java.io.ByteArrayOutputStream

/**
 * Minimal protobuf wire format, enough for the client's appearances messages.
 * Wire types: 0 varint, 1 fixed64, 2 length-delimited, 5 fixed32.
 */
object ProtoWire {
    const val VARINT = 0
    const val FIXED64 = 1
    const val LEN = 2
    const val FIXED32 = 5

    /** Splits a message into its fields, in file order. */
    fun parse(bytes: ByteArray): List<RawField> {
        val r = Reader(bytes)
        val fields = ArrayList<RawField>()
        while (r.position < bytes.size) {
            val key = r.varint()
            val number = (key ushr 3).toInt()
            val wire = (key and 7).toInt()
            val start = r.position
            when (wire) {
                VARINT -> r.varint()
                FIXED64 -> r.skip(8)
                LEN -> r.skip(r.varint().toInt())
                FIXED32 -> r.skip(4)
                else -> throw FormatException("Tipo protobuf inválido $wire no campo $number")
            }
            val payload = if (wire == LEN) {
                // keep only the content, without the length prefix
                val content = Reader(bytes, start)
                val len = content.varint().toInt()
                bytes.copyOfRange(content.position, content.position + len)
            } else {
                bytes.copyOfRange(start, r.position)
            }
            fields += RawField(number, wire, payload)
        }
        return fields
    }

    fun RawField.varint(): Long = Reader(payload).varint()
    fun RawField.int() = varint().toInt()
    fun RawField.bool() = varint() != 0L
    fun RawField.string() = String(payload, Charsets.UTF_8)

    /** Values of a repeated varint field, packed or not. */
    fun repeatedVarints(fields: List<RawField>, number: Int): List<Long> = fields.filter { it.number == number }.flatMap {
        if (it.wireType == LEN) {
            val r = Reader(it.payload)
            buildList { while (r.position < it.payload.size) add(r.varint()) }
        } else listOf(it.varint())
    }

    class Reader(private val bytes: ByteArray, var position: Int = 0) {
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                if (position >= bytes.size) throw FormatException("Varint protobuf truncado")
                val b = bytes[position++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
                if (shift > 63) throw FormatException("Varint protobuf longo demais")
            }
        }

        fun skip(n: Int) {
            if (n < 0 || position + n > bytes.size) throw FormatException("Campo protobuf truncado")
            position += n
        }
    }

    class Writer {
        private val out = ByteArrayOutputStream()

        private fun rawVarint(v: Long) {
            var x = v
            while (true) {
                if (x and 0x7F.inv().toLong() == 0L) { out.write(x.toInt()); return }
                out.write(((x and 0x7F) or 0x80).toInt())
                x = x ushr 7
            }
        }

        private fun key(number: Int, wire: Int) = rawVarint(((number shl 3) or wire).toLong())

        /** Negative ints are sign-extended to 64 bits, as protobuf does for int32. */
        fun varint(number: Int, v: Long) = apply { key(number, VARINT); rawVarint(v) }
        fun int(number: Int, v: Int) = varint(number, v.toLong())
        fun bool(number: Int, v: Boolean) = varint(number, if (v) 1 else 0)
        fun bytes(number: Int, v: ByteArray) = apply { key(number, LEN); rawVarint(v.size.toLong()); out.write(v) }
        fun string(number: Int, v: String) = bytes(number, v.toByteArray(Charsets.UTF_8))
        fun message(number: Int, build: Writer.() -> Unit) = bytes(number, Writer().apply(build).toByteArray())

        fun raw(field: RawField) = apply {
            key(field.number, field.wireType)
            if (field.wireType == LEN) rawVarint(field.payload.size.toLong())
            out.write(field.payload)
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }
}
