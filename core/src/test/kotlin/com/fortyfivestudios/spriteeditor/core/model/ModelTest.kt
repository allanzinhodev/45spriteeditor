package com.fortyfivestudios.spriteeditor.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModelTest {
    @Test
    fun transposeTwiceIsIdentity() {
        val img = PixelImage(3, 2, intArrayOf(1, 2, 3, 4, 5, 6))
        assertEquals(PixelImage(2, 3, intArrayOf(1, 4, 2, 5, 3, 6)), img.transposed())
        assertEquals(img, img.transposed().transposed())
    }

    @Test
    fun outfitSpriteIndexesAreUniqueAndDense() {
        // Outfit: 2x2 tiles, sprite + mask, 4 directions, 3 addons, 2 mount states, 8 frames.
        val g = FrameGroup("Walk", 1, width = 2, height = 2, layers = 2, patternX = 4, patternY = 3, patternZ = 2, frames = 8)
        val seen = HashSet<Int>()
        for (f in 0 until 8) for (z in 0 until 2) for (y in 0 until 3) for (x in 0 until 4)
            for (l in 0 until 2) for (h in 0 until 2) for (w in 0 until 2)
                assertTrue(seen.add(g.spriteIndex(w, h, l, x, y, z, f)))
        assertEquals(g.totalSprites, seen.size)
        assertEquals(0 until g.totalSprites, seen.min()..seen.max())
    }
}
