package com.fortyfivestudios.spriteeditor.core.format

import com.fortyfivestudios.spriteeditor.core.io.FormatException
import com.fortyfivestudios.spriteeditor.core.io.Png
import com.fortyfivestudios.spriteeditor.core.io.ProtoWire
import com.fortyfivestudios.spriteeditor.core.io.ProtoWire.bool
import com.fortyfivestudios.spriteeditor.core.io.ProtoWire.int
import com.fortyfivestudios.spriteeditor.core.io.ProtoWire.string
import com.fortyfivestudios.spriteeditor.core.model.Animation
import com.fortyfivestudios.spriteeditor.core.model.FrameDuration
import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.LoopType
import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import com.fortyfivestudios.spriteeditor.core.model.RawField
import com.fortyfivestudios.spriteeditor.core.model.Thing
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory

/**
 * Assets Editor container (.aec): the client's protobuf `Appearances` message, where each
 * appearance carries its sprites as PNG images in `sprite_data`, in the order of the sprite
 * ids of its frame groups. See the assets-editor-aec skill.
 */
object AecCodec {
    // Appearances
    private const val F_OBJECT = 1
    private const val F_OUTFIT = 2
    private const val F_EFFECT = 3
    private const val F_MISSILE = 4

    // Appearance
    private const val A_ID = 1
    private const val A_FRAME_GROUP = 2
    private const val A_FLAGS = 3
    private const val A_NAME = 4
    private const val A_DESCRIPTION = 5
    private const val A_SPRITE_DATA = 7

    // FrameGroup
    private const val G_FIXED = 1
    private const val G_ID = 2
    private const val G_SPRITE_INFO = 3

    // SpriteInfo
    private const val S_PATTERN_WIDTH = 1
    private const val S_PATTERN_HEIGHT = 2
    private const val S_PATTERN_DEPTH = 3
    private const val S_LAYERS = 4
    private const val S_SPRITE_ID = 5
    private const val S_ANIMATION = 6
    private val SPRITE_INFO_MODELED = setOf(S_PATTERN_WIDTH, S_PATTERN_HEIGHT, S_PATTERN_DEPTH, S_LAYERS, S_SPRITE_ID, S_ANIMATION)

    // SpriteAnimation
    private const val N_START_PHASE = 1
    private const val N_SYNCHRONIZED = 2
    private const val N_RANDOM_START = 3
    private const val N_LOOP_TYPE = 4
    private const val N_LOOP_COUNT = 5
    private const val N_PHASE = 6
    private const val N_MODE = 7

    const val FIXED_OUTFIT_IDLE = 0
    const val FIXED_OUTFIT_MOVING = 1
    const val FIXED_OBJECT_INITIAL = 2

    /** Things of the file, plus top-level fields this app does not edit (kept for round trips). */
    class AecFile(val things: List<Thing>, val extra: List<RawField> = emptyList())

    private val CATEGORY_FIELDS = listOf(F_OBJECT to ThingCategory.ITEM, F_OUTFIT to ThingCategory.OUTFIT, F_EFFECT to ThingCategory.EFFECT, F_MISSILE to ThingCategory.MISSILE)

    fun read(bytes: ByteArray): AecFile {
        val things = ArrayList<Thing>()
        val extra = ArrayList<RawField>()
        for (field in ProtoWire.parse(bytes)) {
            val category = CATEGORY_FIELDS.firstOrNull { it.first == field.number }?.second
            if (category != null && field.wireType == ProtoWire.LEN) things += readAppearance(field.payload, category)
            else extra += field
        }
        return AecFile(things, extra)
    }

    private fun readAppearance(bytes: ByteArray, category: ThingCategory): Thing {
        val fields = ProtoWire.parse(bytes)
        val thing = Thing(fields.firstOrNull { it.number == A_ID }?.int() ?: 0, category)
        thing.aecFlags = fields.firstOrNull { it.number == A_FLAGS }?.payload
        thing.name = fields.firstOrNull { it.number == A_NAME }?.string()
        thing.description = fields.firstOrNull { it.number == A_DESCRIPTION }?.string()
        val spriteData = fields.filter { it.number == A_SPRITE_DATA }.map { it.payload }
        var next = 0
        for (groupField in fields.filter { it.number == A_FRAME_GROUP }) {
            val g = ProtoWire.parse(groupField.payload)
            val fixed = g.firstOrNull { it.number == G_FIXED }?.int() ?: FIXED_OBJECT_INITIAL
            val info = g.firstOrNull { it.number == G_SPRITE_INFO }?.let { ProtoWire.parse(it.payload) }
                ?: throw FormatException("Frame group sem sprite_info no objeto ${thing.id}")
            fun num(n: Int, default: Int = 1) = info.firstOrNull { it.number == n }?.int() ?: default
            val animation = info.firstOrNull { it.number == S_ANIMATION }?.let { readAnimation(it.payload) }
            val frames = animation?.durations?.size?.takeIf { it > 0 } ?: 1
            val count = ProtoWire.repeatedVarints(info, S_SPRITE_ID).size
            if (next + count > spriteData.size) throw FormatException("O objeto ${thing.id} tem ${spriteData.size} imagens em sprite_data, mas precisa de ${next + count}")
            val images = List(count) { Png.decode(spriteData[next + it]) }
            next += count
            val w = images.maxOfOrNull { it.width } ?: 32
            val h = images.maxOfOrNull { it.height } ?: 32
            val cells = Array(count) { i -> images[i].let { if (it.width == w && it.height == h) it else PixelImage(w, h).apply { copyFrom(it, 0, 0, it.width, it.height, 0, 0) } } }
            val clientType = when {
                category == ThingCategory.OUTFIT && fixed == FIXED_OUTFIT_MOVING -> FrameGroup.WALKING
                else -> FrameGroup.IDLE
            }
            val group = FrameGroup(
                name = if (clientType == FrameGroup.WALKING) "Walk" else "Idle",
                clientType = clientType,
                spriteWidth = w, spriteHeight = h,
                layers = num(S_LAYERS), patternX = num(S_PATTERN_WIDTH), patternY = num(S_PATTERN_HEIGHT), patternZ = num(S_PATTERN_DEPTH),
                frames = frames,
                animation = animation?.takeIf { frames > 1 },
                sprites = cells,
            )
            group.aecExtra = info.filter { it.number !in SPRITE_INFO_MODELED }
            thing.frameGroups += group
        }
        return thing
    }

    private fun readAnimation(bytes: ByteArray): Animation {
        val f = ProtoWire.parse(bytes)
        val durations = f.filter { it.number == N_PHASE }.map { phase ->
            val p = ProtoWire.parse(phase.payload)
            FrameDuration(p.firstOrNull { it.number == 1 }?.int() ?: 100, p.firstOrNull { it.number == 2 }?.int() ?: 100)
        }
        val mode = f.firstOrNull { it.number == N_MODE }?.int()
        return Animation(
            synchronized = if (mode != null) mode == 1 else f.firstOrNull { it.number == N_SYNCHRONIZED }?.bool() ?: false,
            loopType = f.firstOrNull { it.number == N_LOOP_TYPE }?.int() ?: LoopType.INFINITE,
            loopCount = f.firstOrNull { it.number == N_LOOP_COUNT }?.int() ?: 0,
            startFrame = f.firstOrNull { it.number == N_START_PHASE }?.int() ?: 0,
            randomStartFrame = f.firstOrNull { it.number == N_RANDOM_START }?.bool() ?: false,
            durations = durations,
        )
    }

    fun write(file: AecFile): ByteArray {
        val w = ProtoWire.Writer()
        var nextSpriteId = 0L
        for ((number, category) in CATEGORY_FIELDS) {
            for (thing in file.things.filter { it.category == category }) {
                w.message(number) { nextSpriteId = writeAppearance(this, thing, nextSpriteId) }
            }
        }
        file.extra.forEach { w.raw(it) }
        return w.toByteArray()
    }

    fun write(vararg things: Thing) = write(AecFile(things.toList()))

    private fun writeAppearance(w: ProtoWire.Writer, thing: Thing, firstSpriteId: Long): Long {
        var spriteId = firstSpriteId
        val groups = thing.clientGroups().let { if (thing.category == ThingCategory.OUTFIT) it else it.take(1) }
        if (groups.isEmpty()) throw FormatException("O objeto ${thing.id} não tem frame group Idle/Walk para gravar em .aec")
        val pngs = ArrayList<ByteArray>()
        w.int(A_ID, thing.id)
        for (group in groups) {
            w.message(A_FRAME_GROUP) {
                val fixed = when {
                    thing.category != ThingCategory.OUTFIT -> FIXED_OBJECT_INITIAL
                    group.clientType == FrameGroup.WALKING -> FIXED_OUTFIT_MOVING
                    else -> FIXED_OUTFIT_IDLE
                }
                int(G_FIXED, fixed)
                int(G_ID, groups.indexOf(group))
                message(G_SPRITE_INFO) {
                    int(S_PATTERN_WIDTH, group.patternX)
                    int(S_PATTERN_HEIGHT, group.patternY)
                    int(S_PATTERN_DEPTH, group.patternZ)
                    int(S_LAYERS, group.layers)
                    for (sprite in group.sprites) {
                        varint(S_SPRITE_ID, spriteId++)
                        pngs += Png.encode(sprite)
                    }
                    if (group.frames > 1) {
                        val a = group.animation ?: Animation(durations = List(group.frames) { FrameDuration(100, 100) })
                        message(S_ANIMATION) {
                            int(N_START_PHASE, a.startFrame)
                            bool(N_SYNCHRONIZED, a.synchronized)
                            bool(N_RANDOM_START, a.randomStartFrame)
                            int(N_LOOP_TYPE, a.loopType)
                            if (a.loopType == LoopType.COUNTED) int(N_LOOP_COUNT, a.loopCount)
                            a.durations.forEach { d -> message(N_PHASE) { int(1, d.minimum); int(2, d.maximum) } }
                            int(N_MODE, if (a.synchronized) 1 else 0)
                        }
                    }
                    group.aecExtra.forEach { raw(it) }
                }
            }
        }
        thing.aecFlags?.let { w.bytes(A_FLAGS, it) }
        thing.name?.let { w.string(A_NAME, it) }
        thing.description?.let { w.string(A_DESCRIPTION, it) }
        pngs.forEach { w.bytes(A_SPRITE_DATA, it) }
        return spriteId
    }
}
