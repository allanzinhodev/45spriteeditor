package com.fortyfivestudios.spriteeditor.core.outfit

import com.fortyfivestudios.spriteeditor.core.editor.Editor
import com.fortyfivestudios.spriteeditor.core.editor.MaskScope
import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.EAST
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.NORTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.SOUTH
import com.fortyfivestudios.spriteeditor.core.model.Thing
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MaskGeneratorTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val yellow = 0xFFFFFF00.toInt()

    @Test
    fun grayLighterMatchesTheScript() {
        // Lightness of pure red is 0.5; +10% gives 0.6 -> 153.
        assertEquals(0xFF999999.toInt(), MaskGenerator.grayLighter(red, 0.1f))
        assertEquals(0xFFFFFFFF.toInt(), MaskGenerator.grayLighter(0xFFF0F0F0.toInt(), 0.5f))
        // (200, 100, 50): (200 + 50) / 510 = 0.4902; + 0 -> 125.
        assertEquals(0x807D7D7D.toInt(), MaskGenerator.grayLighter(0x80C86432.toInt(), 0f))
    }

    private fun outfit(frames: Int) = Thing(1, ThingCategory.OUTFIT, mutableListOf(
        FrameGroup.outfit("Idle", FrameGroup.IDLE, frames, 8),
        FrameGroup.outfit("Walk", FrameGroup.WALKING, frames, 8),
    ))

    @Test
    fun generatesTheMaskOverTheScopeAsOneUndoStep() {
        val thing = outfit(2)
        val idle = thing.frameGroups[0]
        for (f in 0 until 2) for (x in listOf(NORTH, SOUTH)) {
            idle.sprite(0, x, 0, 0, f)[1, 2] = red
            idle.sprite(0, x, 0, 0, f)[3, 4] = blue
        }
        thing.frameGroups[1].sprite(0, SOUTH, 0, 0, 0)[1, 2] = red
        val e = Editor(thing)

        assertEquals(listOf(red, blue), e.maskColors(MaskScope.GROUP))
        assertEquals(2, e.generateMask(setOf(red), yellow, 0.1f, MaskScope.FRAME)) // North and South of frame 1
        e.undo()

        val hits = e.generateMask(setOf(red), yellow, 0.1f, MaskScope.GROUP)
        assertEquals(4, hits) // 2 frames x North and South; East and West follow
        for (f in 0 until 2) for (x in 0 until 4) {
            val (dx, dy) = if (x == EAST || x == 3) 2 to 1 else 1 to 2
            assertEquals(0xFF999999.toInt(), idle.sprite(0, x, 0, 0, f)[dx, dy], "drawing x=$x f=$f")
            assertEquals(yellow, idle.sprite(1, x, 0, 0, f)[dx, dy], "mask x=$x f=$f")
            assertEquals(blue, idle.sprite(0, x, 0, 0, f)[if (dx == 1) 3 else 4, if (dx == 1) 4 else 3])
        }
        assertEquals(red, thing.frameGroups[1].sprite(0, SOUTH, 0, 0, 0)[1, 2]) // other group untouched

        e.undo()
        for (f in 0 until 2) for (x in 0 until 4) {
            assertTrue(idle.sprite(1, x, 0, 0, f).isEmpty())
            assertEquals(red, idle.sprite(0, x, 0, 0, f)[if (x == EAST || x == 3) 2 else 1, if (x == EAST || x == 3) 1 else 2])
        }
        e.redo()
        assertEquals(yellow, idle.sprite(1, SOUTH, 0, 0, 1)[1, 2])
    }

    @Test
    fun scopesPickTheirCells() {
        val e = Editor(outfit(3))
        assertEquals(2 * 2, e.maskCells(MaskScope.FRAME).size) // North, South x on foot, mounted
        assertEquals(2 * 2 * 3, e.maskCells(MaskScope.GROUP).size)
        assertEquals(2 * 2 * 3 * 2, e.maskCells(MaskScope.ALL_GROUPS).size)
        e.derivedDirections = false
        assertEquals(4 * 2, e.maskCells(MaskScope.FRAME).size)
    }
}
