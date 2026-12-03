// hsiToArgb is ported from otlib/utils/ColorUtils.as of ObjectBuilder (MIT), see NOTICE.md.
package com.fortyfivestudios.spriteeditor.core.outfit

import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.PixelImage

/** The client's outfit colors and the colored, composed outfit that the game shows. */
object OutfitColors {
    const val STEPS = 19
    const val VALUES = 7
    const val COUNT = STEPS * VALUES

    /** Colors of a newly created character: head, body, legs, feet. */
    val DEFAULT = intArrayOf(78, 69, 58, 76)
    val PART_LABELS = listOf("Cabeça", "Corpo", "Pernas", "Pés")

    /** Outfit color [index] (0 until 133, a 19 × 7 grid) as opaque ARGB. */
    fun hsiToArgb(index: Int): Int {
        val color = if (index in 0 until COUNT) index else 0
        val h: Double; var s: Double; var i: Double
        if (color % STEPS == 0) {
            h = 0.0; s = 0.0; i = 1 - color.toDouble() / STEPS / VALUES
        } else {
            h = color % STEPS * (1.0 / 18)
            when (color / STEPS) {
                0 -> { s = 0.25; i = 1.0 }
                1 -> { s = 0.25; i = 0.75 }
                2 -> { s = 0.5; i = 0.75 }
                3 -> { s = 0.667; i = 0.75 }
                4 -> { s = 1.0; i = 1.0 }
                5 -> { s = 1.0; i = 0.75 }
                else -> { s = 1.0; i = 0.5 }
            }
        }
        if (i == 0.0) return 0xFF000000.toInt()
        if (s == 0.0) { val v = (i * 255).toInt(); return rgb(v, v, v) }
        val r: Double; val g: Double; val b: Double
        when {
            h < 1.0 / 6 -> { r = i; b = i * (1 - s); g = b + (i - b) * 6 * h }
            h < 2.0 / 6 -> { g = i; b = i * (1 - s); r = g - (i - b) * (6 * h - 1) }
            h < 3.0 / 6 -> { g = i; r = i * (1 - s); b = r + (i - r) * (6 * h - 2) }
            h < 4.0 / 6 -> { b = i; r = i * (1 - s); g = b - (i - r) * (6 * h - 3) }
            h < 5.0 / 6 -> { b = i; g = i * (1 - s); r = g + (i - g) * (6 * h - 4) }
            else -> { r = i; g = i * (1 - s); b = r - (i - g) * (6 * h - 5) }
        }
        return rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
    }

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Which part a mask pixel paints: 0 head (yellow), 1 body (red), 2 legs (green), 3 feet (blue), -1 none. */
    fun partOf(mask: Int): Int {
        if (mask ushr 24 == 0) return -1
        val r = (mask ushr 16) and 0xFF > 25; val g = (mask ushr 8) and 0xFF > 25; val b = mask and 0xFF > 25
        return when {
            r && g -> 0
            r -> 1
            g -> 2
            b -> 3
            else -> -1
        }
    }

    /** [drawing] with each masked pixel multiplied by the color of its part ([colors]: head, body, legs, feet). */
    fun colorize(drawing: PixelImage, mask: PixelImage?, colors: IntArray): PixelImage {
        val out = drawing.copy()
        if (mask == null) return out
        val argb = IntArray(4) { hsiToArgb(colors[it]) }
        for (p in out.pixels.indices) {
            val d = out.pixels[p]
            if (d ushr 24 == 0) continue
            val part = partOf(mask.pixels[p]); if (part < 0) continue
            val c = argb[part]
            val r = ((d ushr 16) and 0xFF) * ((c ushr 16) and 0xFF) / 255
            val g = ((d ushr 8) and 0xFF) * ((c ushr 8) and 0xFF) / 255
            val b = (d and 0xFF) * (c and 0xFF) / 255
            out.pixels[p] = (d and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
        return out
    }

    /**
     * The outfit as the game draws it: the base, then each addon whose bit is set in [addons]
     * (bit 0 = Addon 1), each colorized by its own mask.
     */
    fun compose(group: FrameGroup, x: Int, z: Int, frame: Int, addons: Int, colors: IntArray): PixelImage {
        val out = PixelImage(group.spriteWidth, group.spriteHeight)
        for (y in 0 until group.patternY) {
            if (y > 0 && addons and (1 shl (y - 1)) == 0) continue
            val mask = if (group.layers > 1) group.sprite(1, x, y, z, frame) else null
            over(out, colorize(group.sprite(0, x, y, z, frame), mask, colors))
        }
        return out
    }

    /** Draws [src] over [dst] (source-over). */
    fun over(dst: PixelImage, src: PixelImage) {
        for (p in dst.pixels.indices) {
            val s = src.pixels[p]
            val sa = s ushr 24
            if (sa == 0) continue
            if (sa == 255) { dst.pixels[p] = s; continue }
            val d = dst.pixels[p]
            val da = d ushr 24
            val oa = sa + da * (255 - sa) / 255
            fun ch(shift: Int): Int {
                val sc = (s ushr shift) and 0xFF; val dc = (d ushr shift) and 0xFF
                return (sc * sa + dc * da * (255 - sa) / 255) / oa
            }
            dst.pixels[p] = (oa shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
