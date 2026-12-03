package com.fortyfivestudios.spriteeditor.core.model

/** RGBA image stored as packed ARGB ints, row by row. Alpha 0 is transparent. */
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

    fun crop(x: Int, y: Int, w: Int, h: Int): PixelImage {
        val out = PixelImage(w, h)
        out.copyFrom(this, x, y, w, h, 0, 0)
        return out
    }

    /**
     * Copies raw pixel values (no blending) of a w x h area from [src] at (sx, sy) to this
     * image at (dx, dy). With [transpose], source (x, y) lands on (dx + y, dy + x).
     * Pixels outside either image are skipped.
     */
    fun copyFrom(src: PixelImage, sx: Int, sy: Int, w: Int, h: Int, dx: Int, dy: Int, transpose: Boolean = false) {
        for (y in 0 until h) for (x in 0 until w) {
            val px = sx + x
            val py = sy + y
            val tx = if (transpose) dx + y else dx + x
            val ty = if (transpose) dy + x else dy + y
            if (src.contains(px, py) && contains(tx, ty)) this[tx, ty] = src[px, py]
        }
    }

    /** Smallest rectangle (x, y, w, h) holding every visible pixel, or null if empty. */
    fun visibleBounds(): IntArray? {
        var minX = width; var minY = height; var maxX = -1; var maxY = -1
        for (y in 0 until height) for (x in 0 until width) {
            if (this[x, y] ushr 24 != 0) {
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
        }
        return if (maxX < 0) null else intArrayOf(minX, minY, maxX - minX + 1, maxY - minY + 1)
    }

    override fun equals(other: Any?) =
        other is PixelImage && other.width == width && other.height == height && other.pixels.contentEquals(pixels)

    override fun hashCode() = 31 * (31 * width + height) + pixels.contentHashCode()

    override fun toString() = "PixelImage(${width}x$height)"
}
