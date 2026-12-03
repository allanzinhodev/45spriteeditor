package com.fortyfivestudios.spriteeditor.core.format

// Ported from ObjectBuilder's OBDEncoder (https://github.com/punkice3407/ObjectBuilder),
// MIT License, Copyright (c) 2015 ObjectBuilder contributors. See NOTICE.md.

import com.fortyfivestudios.spriteeditor.core.io.FormatException
import com.fortyfivestudios.spriteeditor.core.io.LeReader
import com.fortyfivestudios.spriteeditor.core.io.LeWriter
import com.fortyfivestudios.spriteeditor.core.io.Lzma
import com.fortyfivestudios.spriteeditor.core.io.putI32
import com.fortyfivestudios.spriteeditor.core.model.Animation
import com.fortyfivestudios.spriteeditor.core.model.FrameDuration
import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.LoopType
import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import com.fortyfivestudios.spriteeditor.core.model.Thing
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory

/** ObjectBuilder .obd: reads v2 and v3, writes v3. See the objectbuilder-obd skill. */
object ObdCodec {
    const val V1 = 100
    const val V2 = 200
    const val V3 = 300
    private const val TILE = 32
    private const val TILE_BYTES = TILE * TILE * 4
    private const val LAST_FLAG = 0xFF

    class Result(val thing: Thing, val obdVersion: Int)

    fun read(file: ByteArray): Result {
        val r = LeReader(Lzma.decompress(file))
        val version = r.u16()
        return when {
            version == V3 || version == V2 -> readV2V3(r, version)
            version >= 710 -> throw FormatException("OBD v1 (cliente $version) ainda não é suportado")
            else -> throw FormatException("Versão de OBD inválida: $version")
        }
    }

    private fun readV2V3(r: LeReader, version: Int): Result {
        val clientVersion = r.u16()
        val category = ThingCategory.fromObd(r.u8())
        val propertiesStart = r.position + 4
        val spritesAt = r.u32().toInt()
        if (spritesAt < propertiesStart || spritesAt > r.bytes.size) throw FormatException("Posição dos sprites inválida: $spritesAt")
        val properties = r.bytes.copyOfRange(propertiesStart, spritesAt)
        if (properties.isEmpty() || properties.last().toInt() and 0xFF != LAST_FLAG) throw FormatException("Bloco de propriedades sem o marcador final 0xFF")
        r.position = spritesAt

        val thing = Thing(0, category).apply {
            this.clientVersion = clientVersion
            obdProperties = properties
        }
        val groupCount = if (version == V3 && category == ThingCategory.OUTFIT) r.u8() else 1
        for (g in 0 until groupCount) {
            // ObjectBuilder ignores the stored type byte and uses the group position.
            if (version == V3 && category == ThingCategory.OUTFIT) r.u8()
            thing.frameGroups += readGroup(r, g, version)
        }
        return Result(thing, version)
    }

    private fun readGroup(r: LeReader, groupIndex: Int, version: Int): FrameGroup {
        val w = r.u8(); val h = r.u8()
        if (w == 0 || h == 0) throw FormatException("Tamanho de frame group inválido ${w}x$h")
        if (w > 1 || h > 1) r.u8() // exact size: derived from the tile count on write
        val layers = r.u8(); val px = r.u8(); val py = r.u8(); val pz = r.u8(); val frames = r.u8()
        if (layers == 0 || px == 0 || py == 0 || pz == 0 || frames == 0) throw FormatException("Frame group com dimensão zero")
        var animation: Animation? = null
        if (frames > 1) {
            val mode = r.u8()
            val loopCount = r.i32()
            val startFrame = r.i8()
            val durations = List(frames) { FrameDuration(r.u32().toInt(), r.u32().toInt()) }
            animation = Animation(
                synchronized = mode == 1,
                loopType = when { loopCount < 0 -> LoopType.PING_PONG; loopCount == 0 -> LoopType.INFINITE; else -> LoopType.COUNTED },
                loopCount = maxOf(loopCount, 0),
                startFrame = maxOf(startFrame, 0),
                randomStartFrame = startFrame < 0,
                durations = durations,
            )
        }
        val group = FrameGroup(
            name = if (groupIndex == 0) "Idle" else "Walk",
            clientType = groupIndex,
            spriteWidth = w * TILE, spriteHeight = h * TILE,
            layers = layers, patternX = px, patternY = py, patternZ = pz, frames = frames,
            animation = animation,
        )
        forEachTile(group, w, h) { cell, tx, ty ->
            r.u32() // sprite id: new ids are given when the object is imported
            val size = if (version == V2) TILE_BYTES else r.u32().toInt()
            if (size != 0 && size != TILE_BYTES) throw FormatException("Tamanho de sprite inválido: $size bytes")
            if (size == TILE_BYTES) {
                val px32 = r.bytes(TILE_BYTES)
                for (i in 0 until TILE * TILE) {
                    val o = i * 4
                    val argb = ((px32[o].toInt() and 0xFF) shl 24) or ((px32[o + 1].toInt() and 0xFF) shl 16) or
                        ((px32[o + 2].toInt() and 0xFF) shl 8) or (px32[o + 3].toInt() and 0xFF)
                    cell[tx + i % TILE, ty + i / TILE] = argb
                }
            }
        }
        return group
    }

    fun write(thing: Thing): ByteArray {
        val groups = thing.clientGroups()
        if (groups.isEmpty()) throw FormatException("O objeto não tem frame group Idle/Walk para gravar em .obd")
        val out = LeWriter()
        out.u16(V3).u16(thing.clientVersion).u8(thing.category.obdValue)
        val offsetAt = out.size
        out.i32(0)
        out.bytes(thing.obdProperties ?: byteArrayOf(LAST_FLAG.toByte()))
        val spritesAt = out.size

        val written = if (thing.category == ThingCategory.OUTFIT) groups else groups.take(1)
        if (thing.category == ThingCategory.OUTFIT) out.u8(written.size)
        var nextId = 1L
        written.forEachIndexed { g, group ->
            if (thing.category == ThingCategory.OUTFIT) out.u8(if (written.size < 2) 1 else g)
            val w = (group.spriteWidth + TILE - 1) / TILE
            val h = (group.spriteHeight + TILE - 1) / TILE
            out.u8(w).u8(h)
            if (w > 1 || h > 1) out.u8(minOf(maxOf(group.spriteWidth, group.spriteHeight), 255))
            out.u8(group.layers).u8(group.patternX).u8(group.patternY).u8(group.patternZ).u8(group.frames)
            if (group.frames > 1) {
                val a = group.animation ?: Animation(durations = List(group.frames) { FrameDuration(100, 100) })
                out.u8(if (a.synchronized) 1 else 0)
                out.i32(when (a.loopType) { LoopType.PING_PONG -> -1; LoopType.INFINITE -> 0; else -> a.loopCount })
                out.u8(if (a.randomStartFrame) -1 else a.startFrame)
                a.durations.forEach { out.u32(it.minimum.toLong()).u32(it.maximum.toLong()) }
            }
            val tile = ByteArray(TILE_BYTES)
            forEachTile(group, w, h) { cell, tx, ty ->
                var empty = true
                for (i in 0 until TILE * TILE) {
                    val x = tx + i % TILE; val y = ty + i / TILE
                    val p = if (cell.contains(x, y)) cell[x, y] else 0
                    if (p ushr 24 != 0) empty = false
                    val o = i * 4
                    tile[o] = (p ushr 24).toByte(); tile[o + 1] = (p ushr 16).toByte(); tile[o + 2] = (p ushr 8).toByte(); tile[o + 3] = p.toByte()
                }
                out.u32(if (empty) 0 else nextId++).u32(TILE_BYTES.toLong()).bytes(tile)
            }
        }
        val bytes = out.toByteArray()
        bytes.putI32(offsetAt, spritesAt)
        return Lzma.compress(bytes)
    }

    /**
     * Visits the 32x32 tiles of every cell in .obd order. Tile (0, 0) is the bottom-right one,
     * the anchor of the client; [block] gets the cell and the tile's top-left pixel in it.
     */
    private inline fun forEachTile(group: FrameGroup, w: Int, h: Int, block: (PixelImage, Int, Int) -> Unit) {
        for (f in 0 until group.frames) for (z in 0 until group.patternZ) for (y in 0 until group.patternY)
            for (x in 0 until group.patternX) for (l in 0 until group.layers) {
                val cell = group.sprite(l, x, y, z, f)
                for (th in 0 until h) for (tw in 0 until w) block(cell, (w - 1 - tw) * TILE, (h - 1 - th) * TILE)
            }
    }
}
