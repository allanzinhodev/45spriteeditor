package com.fortyfivestudios.spriteeditor.core.model

/** RGBA image stored as packed ARGB ints, row by row. 0 is fully transparent. */
class PixelImage(val width: Int, val height: Int, val pixels: IntArray = IntArray(width * height)) {
    init {
        require(width > 0 && height > 0) { "Invalid size ${width}x$height" }
        require(pixels.size == width * height) { "Expected ${width * height} pixels, got ${pixels.size}" }
    }

    fun contains(x: Int, y: Int) = x in 0 until width && y in 0 until height

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]

    operator fun set(x: Int, y: Int, argb: Int) {
        pixels[y * width + x] = argb
    }

    fun copy() = PixelImage(width, height, pixels.copyOf())

    /** (x, y) -> (y, x). Tibia derives East from South and West from North this way. */
    fun transposed(): PixelImage {
        val out = PixelImage(height, width)
        for (y in 0 until height) for (x in 0 until width) out[y, x] = this[x, y]
        return out
    }

    fun isEmpty() = pixels.all { it ushr 24 == 0 }

    override fun equals(other: Any?) =
        other is PixelImage && other.width == width && other.height == height && other.pixels.contentEquals(pixels)

    override fun hashCode() = 31 * (31 * width + height) + pixels.contentHashCode()
}
