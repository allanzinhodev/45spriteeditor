package com.fortyfivestudios.spriteeditor.core.model

// The thing / frame group structure and the sprite index order follow ObjectBuilder
// (https://github.com/punkice3407/ObjectBuilder), MIT License,
// Copyright (c) 2015 ObjectBuilder contributors. See NOTICE.md.

/** Same categories as the Tibia client. [obdValue] is the byte in .obd files. */
enum class ThingCategory(val obdValue: Int) {
    ITEM(1), OUTFIT(2), EFFECT(3), MISSILE(4);

    companion object {
        fun fromObd(value: Int) = entries.firstOrNull { it.obdValue == value }
            ?: throw IllegalArgumentException("Categoria inválida: $value")
    }
}

data class FrameDuration(val minimum: Int, val maximum: Int)

/** Loop types of the client: -1 ping-pong, 0 infinite, 1 counted. */
object LoopType {
    const val PING_PONG = -1
    const val INFINITE = 0
    const val COUNTED = 1
}

data class Animation(
    val synchronized: Boolean = false,
    val loopType: Int = LoopType.INFINITE,
    val loopCount: Int = 0,
    val startFrame: Int = 0,
    val randomStartFrame: Boolean = false,
    val durations: List<FrameDuration>,
)

/** Pattern meanings for outfits. */
object OutfitPattern {
    const val NORTH = 0
    const val EAST = 1
    const val SOUTH = 2
    const val WEST = 3
    const val LAYER_SPRITE = 0
    const val LAYER_MASK = 1
}

/**
 * One named animation of a thing: Idle, Walk, or a custom one such as Attack.
 *
 * Each sprite is a whole cell of [spriteWidth] x [spriteHeight] pixels (for example 64x64).
 * .obd splits a cell into 32x32 tiles on write and joins them on read.
 *
 * [clientType] is the frame group type the client knows: 0 idle (or the only group of an
 * item), 1 walking. A custom group has null: it lives in the project and in sheets only.
 */
class FrameGroup(
    var name: String,
    var clientType: Int?,
    val spriteWidth: Int = 32,
    val spriteHeight: Int = 32,
    val layers: Int = 1,
    val patternX: Int = 1,
    val patternY: Int = 1,
    val patternZ: Int = 1,
    val frames: Int = 1,
    var animation: Animation? = null,
    sprites: Array<PixelImage>? = null,
) {
    val totalSprites get() = layers * patternX * patternY * patternZ * frames

    /** Sprites in the client's order, see [index]. Empty cells are transparent images. */
    val sprites: Array<PixelImage> = sprites ?: Array(totalSprites) { PixelImage(spriteWidth, spriteHeight) }

    /** Extra .aec sprite info fields this model does not edit, kept as raw protobuf fields. */
    var aecExtra: List<RawField> = emptyList()

    init {
        require(this.sprites.size == totalSprites) { "Expected $totalSprites sprites, got ${this.sprites.size}" }
        require(this.sprites.all { it.width == spriteWidth && it.height == spriteHeight }) { "Sprite size must be ${spriteWidth}x$spriteHeight" }
        animation?.let { require(it.durations.size == frames) { "Expected $frames frame durations" } }
    }

    fun index(layer: Int, x: Int, y: Int, z: Int, frame: Int): Int {
        require(layer in 0 until layers && x in 0 until patternX && y in 0 until patternY && z in 0 until patternZ && frame in 0 until frames)
        return (((frame * patternZ + z) * patternY + y) * patternX + x) * layers + layer
    }

    fun sprite(layer: Int, x: Int, y: Int, z: Int, frame: Int) = sprites[index(layer, x, y, z, frame)]

    fun setSprite(layer: Int, x: Int, y: Int, z: Int, frame: Int, image: PixelImage) {
        require(image.width == spriteWidth && image.height == spriteHeight)
        sprites[index(layer, x, y, z, frame)] = image
    }

    companion object {
        const val IDLE = 0
        const val WALKING = 1

        /** An outfit group: 4 directions, base + 2 addons, on foot + mounted, sprite + mask. */
        fun outfit(name: String, clientType: Int?, frames: Int, size: Int = 64, durationMs: Int = 100) = FrameGroup(
            name, clientType, size, size, layers = 2, patternX = 4, patternY = 3, patternZ = 2, frames = frames,
            animation = if (frames > 1) Animation(durations = List(frames) { FrameDuration(durationMs, durationMs) }) else null,
        )
    }
}

/** A raw protobuf field kept as read: field number, wire type and encoded payload. */
class RawField(val number: Int, val wireType: Int, val payload: ByteArray)

class Thing(
    var id: Int,
    val category: ThingCategory,
    val frameGroups: MutableList<FrameGroup> = mutableListOf(),
) {
    /** Client version of the .obd this thing came from (for example 1098). */
    var clientVersion: Int = 1098

    /** .obd v2/v3 property block (flags up to and including 0xFF), kept as is. */
    var obdProperties: ByteArray? = null

    /** .aec appearance flags message, kept as is. */
    var aecFlags: ByteArray? = null
    var name: String? = null
    var description: String? = null

    /** Groups the client knows, in client order (idle before walking). */
    fun clientGroups() = frameGroups.filter { it.clientType != null }.sortedBy { it.clientType }
}
