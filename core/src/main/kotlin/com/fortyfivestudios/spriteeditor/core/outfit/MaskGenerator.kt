// Ported from "Gerar Mascara.lua" of opentibia-tools (MIT), see NOTICE.md.
package com.fortyfivestudios.spriteeditor.core.outfit

import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Gerar Máscara: the pixels of the chosen colors turn gray and lighter in the drawing, and the
 * same pixels of the mask are painted with the mask color. The script paints the mask 64 px to
 * the right in the edit file; here the mask is layer 1 of the same cell, so there is no offset.
 */
object MaskGenerator {
    val MASK_COLORS = listOf(
        "Amarelo (cabeça)" to 0xFFFFFF00.toInt(),
        "Vermelho (corpo)" to 0xFFFF0000.toInt(),
        "Verde (pernas)" to 0xFF00FF00.toInt(),
        "Azul (pés)" to 0xFF0000FF.toInt(),
    )

    /** Saturation 0 and HSL lightness + [amount] (0..1), capped at white. Alpha is kept. */
    fun grayLighter(argb: Int, amount: Float): Int {
        val r = (argb ushr 16) and 0xFF; val g = (argb ushr 8) and 0xFF; val b = argb and 0xFF
        val lightness = min(1.0, (max(r, max(g, b)) + min(r, min(g, b))) / 510.0 + amount)
        val v = floor(lightness * 255 + 0.5).toInt()
        return (argb and 0xFF000000.toInt()) or (v shl 16) or (v shl 8) or v
    }

    /** Recolors [drawing] and paints [mask] in place. Returns the number of pixels changed. */
    fun apply(drawing: PixelImage, mask: PixelImage, colors: Set<Int>, maskColor: Int, amount: Float): Int {
        require(drawing.width == mask.width && drawing.height == mask.height)
        val gray = HashMap<Int, Int>()
        var hits = 0
        for (i in drawing.pixels.indices) {
            val p = drawing.pixels[i]
            if (p ushr 24 == 0 || p !in colors) continue
            drawing.pixels[i] = gray.getOrPut(p) { grayLighter(p, amount) }
            mask.pixels[i] = maskColor
            hits++
        }
        return hits
    }

    /** Opaque colors of [images], most used first. */
    fun colorsOf(images: List<PixelImage>): List<Int> {
        val count = HashMap<Int, Int>()
        for (img in images) for (p in img.pixels) if (p ushr 24 != 0) count[p] = (count[p] ?: 0) + 1
        return count.entries.sortedByDescending { it.value }.map { it.key }
    }
}
