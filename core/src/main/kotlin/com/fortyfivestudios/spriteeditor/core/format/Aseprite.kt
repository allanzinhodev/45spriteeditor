package com.fortyfivestudios.spriteeditor.core.format

// Written from the public Aseprite file format specification:
// https://github.com/aseprite/aseprite/blob/main/docs/ase-file-specs.md

import com.fortyfivestudios.spriteeditor.core.io.FormatException
import com.fortyfivestudios.spriteeditor.core.io.LeReader
import com.fortyfivestudios.spriteeditor.core.io.LeWriter
import com.fortyfivestudios.spriteeditor.core.io.putI32
import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/** A flat RGBA Aseprite document: image layers, frames, cels, tags and slices. */
class AseDocument(
    val width: Int,
    val height: Int,
    val layers: List<AseLayer>,
    val frameDurations: List<Int>,
    val tags: List<AseTag> = emptyList(),
    val slices: List<AseSlice> = emptyList(),
    val gridSize: Int = 0,
) {
    /** Cel images, each the size of the canvas, by (layer index, frame index). */
    val cels = HashMap<Pair<Int, Int>, PixelImage>()

    val frames get() = frameDurations.size

    fun cel(layer: Int, frame: Int) = cels[layer to frame]

    fun layerIndex(name: String) = layers.indexOfFirst { it.name == name }
}

class AseLayer(val name: String, val blendMode: Int = BLEND_NORMAL, val opacity: Int = 255, val visible: Boolean = true) {
    companion object {
        const val BLEND_NORMAL = 0
        const val BLEND_MULTIPLY = 1
    }
}

/** [color] is 0xRRGGBB. */
class AseTag(val name: String, val from: Int, val to: Int, val color: Int)

class AseSlice(val name: String, val x: Int, val y: Int, val width: Int, val height: Int)

object Aseprite {
    private const val MAGIC = 0xA5E0
    private const val FRAME_MAGIC = 0xF1FA
    private const val CHUNK_LAYER = 0x2004
    private const val CHUNK_CEL = 0x2005
    private const val CHUNK_TAGS = 0x2018
    private const val CHUNK_USER_DATA = 0x2020
    private const val CHUNK_SLICE = 0x2022

    fun write(doc: AseDocument): ByteArray {
        val out = LeWriter()
        // header (128 bytes)
        out.i32(0).u16(MAGIC).u16(doc.frames).u16(doc.width).u16(doc.height).u16(32)
        out.i32(1) // flags: layer opacity is valid
        out.u16(doc.frameDurations.firstOrNull() ?: 100).i32(0).i32(0)
        out.u8(0).zeros(3).u16(0).u8(1).u8(1)
        out.u16(0).u16(0).u16(doc.gridSize).u16(doc.gridSize)
        out.zeros(84)

        for (frame in 0 until doc.frames) {
            val chunks = ArrayList<ByteArray>()
            if (frame == 0) {
                doc.layers.forEach { chunks += layerChunk(it) }
                if (doc.tags.isNotEmpty()) {
                    chunks += tagsChunk(doc.tags)
                    doc.tags.forEach { chunks += chunk(CHUNK_USER_DATA, LeWriter().i32(2).u8(it.color ushr 16).u8(it.color ushr 8).u8(it.color).u8(255)) }
                }
                doc.slices.forEach { chunks += sliceChunk(it) }
            }
            for (layer in doc.layers.indices) {
                val image = doc.cel(layer, frame) ?: continue
                celChunk(layer, image)?.let { chunks += it }
            }
            val body = chunks.fold(ByteArrayOutputStream()) { acc, c -> acc.apply { write(c) } }.toByteArray()
            out.i32(16 + body.size).u16(FRAME_MAGIC).u16(minOf(chunks.size, 0xFFFF)).u16(doc.frameDurations[frame]).zeros(2).i32(chunks.size)
            out.bytes(body)
        }
        val bytes = out.toByteArray()
        bytes.putI32(0, bytes.size)
        return bytes
    }

    private fun chunk(type: Int, data: LeWriter): ByteArray {
        val body = data.toByteArray()
        return LeWriter().i32(6 + body.size).u16(type).bytes(body).toByteArray()
    }

    private fun LeWriter.string(s: String) = apply { val b = s.toByteArray(Charsets.UTF_8); u16(b.size); bytes(b) }

    private fun layerChunk(layer: AseLayer) = chunk(CHUNK_LAYER, LeWriter()
        .u16(if (layer.visible) 3 else 2).u16(0).u16(0).u16(0).u16(0)
        .u16(layer.blendMode).u8(layer.opacity).zeros(3).string(layer.name))

    private fun tagsChunk(tags: List<AseTag>) = chunk(CHUNK_TAGS, LeWriter().apply {
        u16(tags.size).zeros(8)
        for (t in tags) {
            u16(t.from).u16(t.to).u8(0).u16(0).zeros(6)
            u8(t.color ushr 16).u8(t.color ushr 8).u8(t.color).u8(0)
            string(t.name)
        }
    })

    private fun sliceChunk(s: AseSlice) = chunk(CHUNK_SLICE, LeWriter()
        .i32(1).i32(0).i32(0).string(s.name)
        .i32(0).i32(s.x).i32(s.y).i32(s.width).i32(s.height))

    /** Writes only the visible part of the cel, zlib compressed. Null when the cel is empty. */
    private fun celChunk(layer: Int, image: PixelImage): ByteArray? {
        val (bx, by, bw, bh) = image.visibleBounds()?.toList() ?: return null
        val raw = ByteArray(bw * bh * 4)
        var o = 0
        for (y in by until by + bh) for (x in bx until bx + bw) {
            val p = image[x, y]
            raw[o++] = (p ushr 16).toByte(); raw[o++] = (p ushr 8).toByte(); raw[o++] = p.toByte(); raw[o++] = (p ushr 24).toByte()
        }
        val zipped = ByteArrayOutputStream().also { DeflaterOutputStream(it).use { z -> z.write(raw) } }.toByteArray()
        return chunk(CHUNK_CEL, LeWriter()
            .u16(layer).u16(bx).u16(by).u8(255).u16(2).u16(0).zeros(5)
            .u16(bw).u16(bh).bytes(zipped))
    }

    /** Reads RGBA files with image layers. Group and tilemap layers are not supported. */
    fun read(bytes: ByteArray): AseDocument {
        val r = LeReader(bytes)
        r.u32()
        if (r.u16() != MAGIC) throw FormatException("Não é um arquivo .aseprite")
        val frames = r.u16(); val width = r.u16(); val height = r.u16(); val depth = r.u16()
        if (depth != 32) throw FormatException("Só arquivos .aseprite em RGBA são suportados (este tem $depth bits)")
        r.position = 128

        val layers = ArrayList<AseLayer>()
        val tags = ArrayList<AseTag>()
        val slices = ArrayList<AseSlice>()
        val durations = ArrayList<Int>()
        val cels = HashMap<Pair<Int, Int>, PixelImage>()
        val links = ArrayList<Triple<Int, Int, Int>>()
        for (frame in 0 until frames) {
            val frameStart = r.position
            val frameSize = r.u32().toInt()
            if (r.u16() != FRAME_MAGIC) throw FormatException("Frame $frame inválido")
            val oldCount = r.u16()
            durations += r.u16()
            r.skip(2)
            val newCount = r.u32().toInt()
            val count = if (newCount != 0) newCount else oldCount
            repeat(count) {
                val chunkStart = r.position
                val size = r.u32().toInt()
                val type = r.u16()
                when (type) {
                    CHUNK_LAYER -> {
                        val flags = r.u16(); val layerType = r.u16(); r.u16(); r.skip(4)
                        val blend = r.u16(); val opacity = r.u8(); r.skip(3)
                        val name = String(r.bytes(r.u16()), Charsets.UTF_8)
                        if (layerType != 0) throw FormatException("A layer \"$name\" é grupo ou tilemap, que não são suportados")
                        layers += AseLayer(name, blend, opacity, flags and 1 != 0)
                    }
                    CHUNK_CEL -> {
                        val layer = r.u16(); val x = r.i16(); val y = r.i16(); r.u8()
                        val celType = r.u16(); r.skip(7)
                        when (celType) {
                            0, 2 -> {
                                val w = r.u16(); val h = r.u16()
                                val raw = if (celType == 0) r.bytes(w * h * 4) else inflate(r.bytes(chunkStart + size - r.position), w * h * 4)
                                val canvas = PixelImage(width, height)
                                for (i in 0 until w * h) {
                                    val px = x + i % w; val py = y + i / w
                                    if (canvas.contains(px, py)) {
                                        val o = i * 4
                                        canvas[px, py] = ((raw[o + 3].toInt() and 0xFF) shl 24) or ((raw[o].toInt() and 0xFF) shl 16) or
                                            ((raw[o + 1].toInt() and 0xFF) shl 8) or (raw[o + 2].toInt() and 0xFF)
                                    }
                                }
                                cels[layer to frame] = canvas
                            }
                            1 -> links += Triple(layer, frame, r.u16())
                            else -> throw FormatException("Cel de tilemap não é suportado")
                        }
                    }
                    CHUNK_TAGS -> {
                        val n = r.u16(); r.skip(8)
                        repeat(n) {
                            val from = r.u16(); val to = r.u16(); r.skip(1 + 2 + 6)
                            val rgb = (r.u8() shl 16) or (r.u8() shl 8) or r.u8(); r.skip(1)
                            tags += AseTag(String(r.bytes(r.u16()), Charsets.UTF_8), from, to, rgb)
                        }
                    }
                    CHUNK_SLICE -> {
                        val keys = r.u32().toInt(); r.skip(8)
                        val name = String(r.bytes(r.u16()), Charsets.UTF_8)
                        if (keys > 0) {
                            r.u32()
                            slices += AseSlice(name, r.i32(), r.i32(), r.i32(), r.i32())
                        }
                    }
                }
                r.position = chunkStart + size
            }
            r.position = frameStart + frameSize
        }
        for ((layer, frame, source) in links) cels[layer to source]?.let { cels[layer to frame] = it.copy() }
        return AseDocument(width, height, layers, durations, tags, slices).also { it.cels.putAll(cels) }
    }

    private fun inflate(data: ByteArray, expected: Int): ByteArray {
        val inflater = Inflater()
        inflater.setInput(data)
        val out = ByteArray(expected)
        var n = 0
        while (n < expected && !inflater.finished()) {
            val r = inflater.inflate(out, n, expected - n)
            if (r == 0 && inflater.needsInput()) break
            n += r
        }
        inflater.end()
        if (n != expected) throw FormatException("Cel comprimido incompleto")
        return out
    }
}
