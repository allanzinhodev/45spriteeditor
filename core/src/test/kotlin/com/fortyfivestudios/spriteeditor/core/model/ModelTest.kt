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
        val g = FrameGroup.outfit("Walk", FrameGroup.WALKING, frames = 8)
        val seen = HashSet<Int>()
        for (f in 0 until 8) for (z in 0 until 2) for (y in 0 until 3) for (x in 0 until 4) for (l in 0 until 2)
            assertTrue(seen.add(g.index(l, x, y, z, f)))
        assertEquals(g.totalSprites, seen.size)
        assertEquals(0 until g.totalSprites, seen.min()..seen.max())
    }

    @Test
    fun copyFromTransposes() {
        val src = PixelImage(2, 1, intArrayOf(1, 2))
        val dst = PixelImage(3, 3)
        dst.copyFrom(src, 0, 0, 2, 1, 1, 0, transpose = true)
        assertEquals(1, dst[1, 0])
        assertEquals(2, dst[1, 1])
    }
}
