package com.fortyfivestudios.spriteeditor.core.model

// The thing / frame group structure and the sprite index order follow ObjectBuilder
// (https://github.com/punkice3407/ObjectBuilder), MIT License,
// Copyright (c) 2015 ObjectBuilder contributors. See NOTICE.md.

/** Same categories as the Tibia client and ObjectBuilder. */
enum class ThingCategory { ITEM, OUTFIT, EFFECT, MISSILE }

enum class AnimationMode { ASYNCHRONOUS, SYNCHRONOUS }

data class FrameDuration(val minimum: Int, val maximum: Int)

data class Animation(
    val mode: AnimationMode = AnimationMode.ASYNCHRONOUS,
    val loopCount: Int = 0,
    val startFrame: Int = 0,
    val durations: List<FrameDuration> = emptyList(),
)

/**
 * One named animation of a thing (Idle, Walk, or a custom one such as Attack).
 * [obdType] is the frame group type the client knows (0 idle, 1 walking); a custom
 * group has null and is not written to .obd.
 */
class FrameGroup(
    val name: String,
    val obdType: Int?,
    val width: Int = 1,
    val height: Int = 1,
    val exactSize: Int = 32,
    val layers: Int = 1,
    val patternX: Int = 1,
    val patternY: Int = 1,
    val patternZ: Int = 1,
    val frames: Int = 1,
    val animation: Animation = Animation(),
    val tileSize: Int = 32,
) {
    val totalSprites get() = width * height * layers * patternX * patternY * patternZ * frames

    /** Sprite tiles, in the client's order. Null is an empty tile. */
    val sprites: Array<PixelImage?> = arrayOfNulls(totalSprites)

    fun spriteIndex(w: Int, h: Int, layer: Int, x: Int, y: Int, z: Int, frame: Int): Int =
        ((((((frame % frames) * patternZ + z) * patternY + y) * patternX + x) * layers + layer) * height + h) * width + w
}

class Thing(
    val id: Int,
    val category: ThingCategory,
    val frameGroups: MutableList<FrameGroup> = mutableListOf(),
    /** Client properties read from .obd, kept as is (not edited in the MVP). */
    var rawProperties: ByteArray = ByteArray(0),
)
