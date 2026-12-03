package com.fortyfivestudios.spriteeditor.core.editor

import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.EAST
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.SOUTH
import com.fortyfivestudios.spriteeditor.core.model.Thing
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditorTest {
    private val red = 0xFFFF0000.toInt()
    private fun outfit() = Thing(1, ThingCategory.OUTFIT, mutableListOf(FrameGroup.outfit("Idle", FrameGroup.IDLE, 1, 8)))

    @Test
    fun strokeDrawsAGaplessLineAndUndoes() {
        val e = Editor(outfit())
        e.beginStroke(Tool.PENCIL, red, 0, 0)
        e.moveStroke(7, 3)
        e.endStroke()
        assertEquals(8, e.image.pixels.count { it == red }) // one pixel per column
        e.undo()
        assertTrue(e.image.isEmpty())
        e.redo()
        assertEquals(red, e.image[7, 3])
    }

    @Test
    fun southChangesAreMirroredToEastByTransposition() {
        val e = Editor(outfit())
        assertEquals(SOUTH, e.cell.x)
        e.beginStroke(Tool.PENCIL, red, 5, 1); e.endStroke()
        assertEquals(red, e.group.sprite(0, EAST, 0, 0, 0)[1, 5])
        e.undo()
        assertTrue(e.group.sprite(0, EAST, 0, 0, 0).isEmpty())
    }

    @Test
    fun derivedDirectionIsReadOnly() {
        val e = Editor(outfit())
        e.cell = e.cell.copy(x = EAST)
        assertFalse(e.beginStroke(Tool.PENCIL, red, 0, 0))
    }

    @Test
    fun fillStopsAtOtherColors() {
        val e = Editor(outfit())
        e.beginStroke(Tool.PENCIL, red, 3, 0); e.moveStroke(3, 7); e.endStroke() // vertical wall
        e.fill(0, 0, 0xFF00FF00.toInt())
        assertEquals(24, e.image.pixels.count { it == 0xFF00FF00.toInt() })
        e.undo()
        assertEquals(0, e.image.pixels.count { it == 0xFF00FF00.toInt() })
    }

    @Test
    fun cancelRestoresTheCell() {
        val e = Editor(outfit())
        e.beginStroke(Tool.PENCIL, red, 1, 1); e.moveStroke(4, 4)
        e.cancelStroke()
        assertTrue(e.image.isEmpty())
        assertFalse(e.canUndo)
    }
}
