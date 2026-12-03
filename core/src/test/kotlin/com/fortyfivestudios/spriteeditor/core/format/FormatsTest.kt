package com.fortyfivestudios.spriteeditor.core.format

import com.fortyfivestudios.spriteeditor.core.io.LeReader
import com.fortyfivestudios.spriteeditor.core.io.Lzma
import com.fortyfivestudios.spriteeditor.core.io.Png
import com.fortyfivestudios.spriteeditor.core.io.ProtoWire
import com.fortyfivestudios.spriteeditor.core.model.Animation
import com.fortyfivestudios.spriteeditor.core.model.FrameDuration
import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.LoopType
import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import com.fortyfivestudios.spriteeditor.core.model.RawField
import com.fortyfivestudios.spriteeditor.core.model.Thing
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

fun randomImage(w: Int, h: Int, rnd: Random) = PixelImage(w, h, IntArray(w * h) {
    // a third transparent, the rest opaque or translucent
    when (rnd.nextInt(3)) { 0 -> 0; 1 -> rnd.nextInt() or (0xFF shl 24); else -> rnd.nextInt() }
})

fun randomOutfit(seed: Int = 1, size: Int = 64): Thing {
    val rnd = Random(seed)
    val thing = Thing(7, ThingCategory.OUTFIT)
    for ((name, type, frames) in listOf(Triple("Idle", FrameGroup.IDLE, 1), Triple("Walk", FrameGroup.WALKING, 8))) {
        val g = FrameGroup.outfit(name, type, frames, size)
        for (i in g.sprites.indices) g.sprites[i] = randomImage(size, size, rnd)
        thing.frameGroups += g
    }
    return thing
}

fun assertSameSprites(expected: FrameGroup, actual: FrameGroup) {
    assertEquals(expected.spriteWidth, actual.spriteWidth)
    assertEquals(expected.spriteHeight, actual.spriteHeight)
    assertEquals(listOf(expected.layers, expected.patternX, expected.patternY, expected.patternZ, expected.frames),
        listOf(actual.layers, actual.patternX, actual.patternY, actual.patternZ, actual.frames))
    for (i in expected.sprites.indices) assertEquals(expected.sprites[i], actual.sprites[i], "sprite $i")
}

class FormatsTest {
    @Test
    fun pngRoundTrip() {
        val img = randomImage(37, 19, Random(3))
        assertEquals(img, Png.decode(Png.encode(img)))
    }

    @Test
    fun lzmaRoundTripUsesLzmaAloneHeader() {
        val data = ByteArray(10_000) { (it % 7).toByte() }
        val packed = Lzma.compress(data)
        assertEquals(data.size.toLong(), LeReader(packed, 5).u32()) // size after 5 property bytes
        assertContentEquals(data, Lzma.decompress(packed))
    }

    @Test
    fun protobufNegativeIntRoundTrip() {
        val bytes = ProtoWire.Writer().int(4, -1).int(5, 300).toByteArray()
        val fields = ProtoWire.parse(bytes)
        with(ProtoWire) {
            assertEquals(-1, fields[0].int())
            assertEquals(300, fields[1].int())
        }
    }

    @Test
    fun obdV3RoundTripKeepsSpritesAnimationAndProperties() {
        val thing = randomOutfit()
        thing.obdProperties = byteArrayOf(0x19, 8, 0, 8, 0, 0xFF.toByte()) // HAS_OFFSET 8,8
        thing.frameGroups[1].animation = Animation(synchronized = true, loopType = LoopType.PING_PONG, randomStartFrame = true,
            durations = List(8) { FrameDuration(100 + it, 200 + it) })
        val back = ObdCodec.read(ObdCodec.write(thing))
        assertEquals(ObdCodec.V3, back.obdVersion)
        assertEquals(ThingCategory.OUTFIT, back.thing.category)
        assertContentEquals(thing.obdProperties, back.thing.obdProperties)
        assertEquals(2, back.thing.frameGroups.size)
        thing.frameGroups.zip(back.thing.frameGroups).forEach { (a, b) -> assertSameSprites(a, b) }
        assertEquals(thing.frameGroups[1].animation, back.thing.frameGroups[1].animation)
    }

    @Test
    fun obdFirstTileIsTheBottomRightOne() {
        val g = FrameGroup("Idle", FrameGroup.IDLE, 64, 64)
        val cell = g.sprites[0]
        for (y in 0 until 64) for (x in 0 until 64) cell[x, y] = (0xFF shl 24) or ((x / 32) shl 8) or (y / 32) // quadrant id
        val raw = LeReader(Lzma.decompress(ObdCodec.write(Thing(1, ThingCategory.ITEM, mutableListOf(g)))))
        raw.position = 5
        raw.position = raw.u32().toInt() // sprites
        raw.skip(2 + 1 + 5) // w, h, exact size, layers..frames
        raw.u32(); raw.u32() // id, size
        val first = raw.bytes(4)
        assertContentEquals(byteArrayOf(-1, 0, 1, 1), first) // ARGB of quadrant (1, 1)
    }

    @Test
    fun obdWithoutClientGroupFails() {
        val thing = Thing(1, ThingCategory.OUTFIT, mutableListOf(FrameGroup.outfit("Attack", null, 2)))
        kotlin.test.assertFailsWith<com.fortyfivestudios.spriteeditor.core.io.FormatException> { ObdCodec.write(thing) }
    }

    @Test
    fun aecRoundTripKeepsFlagsNameAndExtraFields() {
        val outfit = randomOutfit(seed = 2)
        outfit.aecFlags = ProtoWire.Writer().bool(2, true).toByteArray()
        outfit.name = "Citizen"
        outfit.frameGroups[0].aecExtra = listOf(RawField(7, ProtoWire.VARINT, byteArrayOf(64)))
        outfit.frameGroups[1].animation = Animation(loopType = LoopType.PING_PONG, durations = List(8) { FrameDuration(50, 80) })
        val item = Thing(3031, ThingCategory.ITEM, mutableListOf(FrameGroup("Idle", FrameGroup.IDLE, 32, 32).also { it.sprites[0] = randomImage(32, 32, Random(9)) }))
        val custom = FrameGroup.outfit("Attack", null, 2)
        outfit.frameGroups += custom

        val file = AecCodec.read(AecCodec.write(outfit, item))
        assertEquals(2, file.things.size)
        val item2 = file.things.first { it.category == ThingCategory.ITEM }
        assertEquals(3031, item2.id)
        assertSameSprites(item.frameGroups[0], item2.frameGroups[0])
        val outfit2 = file.things.first { it.category == ThingCategory.OUTFIT }
        assertEquals("Citizen", outfit2.name)
        assertContentEquals(outfit.aecFlags, outfit2.aecFlags)
        assertEquals(2, outfit2.frameGroups.size) // the custom group stays out
        outfit.frameGroups.take(2).zip(outfit2.frameGroups).forEach { (a, b) -> assertSameSprites(a, b) }
        assertEquals(outfit.frameGroups[1].animation, outfit2.frameGroups[1].animation)
        assertEquals(FrameGroup.WALKING, outfit2.frameGroups[1].clientType)
        assertContentEquals(byteArrayOf(64), outfit2.frameGroups[0].aecExtra.single().payload)
    }

    @Test
    fun asepriteRoundTrip() {
        val doc = AseDocument(8, 4, listOf(AseLayer("A"), AseLayer("B", AseLayer.BLEND_MULTIPLY, 230)), listOf(100, 150),
            listOf(AseTag("Idle", 0, 0, 0x62AAE7), AseTag("Walk", 1, 1, 0x65C37B)), listOf(AseSlice("Norte", 0, 0, 4, 4)), gridSize = 4)
        doc.cels[0 to 0] = randomImage(8, 4, Random(4))
        doc.cels[1 to 1] = PixelImage(8, 4).also { it[5, 2] = 0xFFFF0000.toInt() }
        val back = Aseprite.read(Aseprite.write(doc))
        assertEquals(listOf("A", "B"), back.layers.map { it.name })
        assertEquals(listOf(0, 1), back.layers.map { it.blendMode })
        assertEquals(230, back.layers[1].opacity)
        assertEquals(listOf(100, 150), back.frameDurations)
        assertEquals(listOf("Idle" to 0, "Walk" to 1), back.tags.map { it.name to it.from })
        assertEquals("Norte", back.slices.single().name)
        assertEquals(doc.cels[0 to 0], back.cel(0, 0))
        assertEquals(doc.cels[1 to 1], back.cel(1, 1))
        assertNull(back.cel(1, 0))
    }
}
