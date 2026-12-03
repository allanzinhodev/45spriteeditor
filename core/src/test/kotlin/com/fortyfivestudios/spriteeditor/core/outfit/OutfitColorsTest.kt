package com.fortyfivestudios.spriteeditor.core.outfit

import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.SOUTH
import kotlin.test.Test
import kotlin.test.assertEquals

class OutfitColorsTest {
    @Test
    fun hsiTableMatchesTheClientPalette() {
        assertEquals(0xFFFFFFFF.toInt(), OutfitColors.hsiToArgb(0))
        assertEquals(0xFFFFD4BF.toInt(), OutfitColors.hsiToArgb(1))
        assertEquals(0xFF7F0000.toInt(), OutfitColors.hsiToArgb(132))
        assertEquals(0xFFDADADA.toInt(), OutfitColors.hsiToArgb(19)) // gray column, second row
        assertEquals(OutfitColors.hsiToArgb(0), OutfitColors.hsiToArgb(500)) // out of range -> 0
    }

    @Test
    fun maskColorsSelectParts() {
        assertEquals(0, OutfitColors.partOf(0xFFFFFF00.toInt()))
        assertEquals(1, OutfitColors.partOf(0xFFFF0000.toInt()))
        assertEquals(2, OutfitColors.partOf(0xFF00FF00.toInt()))
        assertEquals(3, OutfitColors.partOf(0xFF0000FF.toInt()))
        assertEquals(-1, OutfitColors.partOf(0))
    }

    @Test
    fun composeColorizesTheBaseAndOnlyTheChosenAddons() {
        val g = FrameGroup.outfit("Idle", FrameGroup.IDLE, 1, 8)
        val white = 0xFFFFFFFF.toInt()
        g.sprite(0, SOUTH, 0, 0, 0)[1, 1] = white
        g.sprite(1, SOUTH, 0, 0, 0)[1, 1] = 0xFFFF0000.toInt() // body
        g.sprite(0, SOUTH, 0, 0, 0)[2, 2] = 0xFF102030.toInt() // not masked: kept
        g.sprite(0, SOUTH, 1, 0, 0)[3, 3] = white // Addon 1
        g.sprite(0, SOUTH, 2, 0, 0)[4, 4] = white // Addon 2

        val colors = intArrayOf(0, 132, 0, 0)
        val img = OutfitColors.compose(g, SOUTH, 0, 0, addons = 0b10, colors)
        assertEquals(0xFF7F0000.toInt(), img[1, 1])
        assertEquals(0xFF102030.toInt(), img[2, 2])
        assertEquals(0, img[3, 3])
        assertEquals(white, img[4, 4])
    }
}
