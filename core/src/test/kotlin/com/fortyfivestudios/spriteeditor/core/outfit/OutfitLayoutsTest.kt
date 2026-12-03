package com.fortyfivestudios.spriteeditor.core.outfit

import com.fortyfivestudios.spriteeditor.core.format.Aseprite
import com.fortyfivestudios.spriteeditor.core.format.assertSameSprites
import com.fortyfivestudios.spriteeditor.core.format.randomOutfit
import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.EAST
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.NORTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.SOUTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.WEST
import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import kotlin.test.Test
import kotlin.test.assertEquals

class OutfitLayoutsTest {
    @Test
    fun sheetOf16FramesIs1024x3072AndRoundTrips() {
        val thing = randomOutfit(size = 64).apply {
            frameGroups.clear()
            frameGroups += randomOutfit(5).frameGroups.map { g ->
                FrameGroup.outfit(g.name, g.clientType, 8).also { n -> for (i in n.sprites.indices) n.sprites[i] = g.sprites[i % g.sprites.size] }
            }
        }
        for (order in SheetOrder.entries) {
            val sheet = OutfitLayouts.exportSheet(thing, order)
            assertEquals(1024 to 3072, sheet.width to sheet.height)
            val back = OutfitLayouts.importSheet(sheet, order)
            assertEquals(listOf("Idle" to 8, "Walk" to 8), back.frameGroups.map { it.name to it.frames })
            thing.frameGroups.zip(back.frameGroups).forEach { (a, b) -> assertSameSprites(a, b) }
        }
    }

    @Test
    fun sheetCellMatchesMontarOutfitFormula() {
        // Montar Outfit.lua: x = (strip % 2) * 512 + direction * 128 + mask * 64, y = floor(strip / 2) * 64
        val thing = randomOutfit()
        val g = thing.frameGroups[1] // Walk, frames 1..8 of the sheet
        val sheet = OutfitLayouts.exportSheet(thing, SheetOrder.BY_FRAME)
        val frame = 1 + 2; val category = 4; val direction = SOUTH; val mask = 1 // walk frame 2, mounted addon 1
        val strip = frame * 6 + category
        val cell = sheet.crop((strip % 2) * 512 + direction * 128 + mask * 64, (strip / 2) * 64, 64, 64)
        assertEquals(g.sprite(mask, direction, 1, 1, 2), cell)
    }

    @Test
    fun nineFrameSheetSplitsIntoOneIdleAndEightWalk() {
        val sheet = PixelImage(1024, 1728)
        assertEquals(listOf(1, 8), OutfitLayouts.importSheet(sheet).frameGroups.map { it.frames })
    }

    @Test
    fun asepriteEditFileRoundTripDerivesEastAndWest() {
        val thing = randomOutfit()
        thing.frameGroups += FrameGroup.outfit("Attack", null, 3)
        thing.frameGroups.forEach { OutfitLayouts.deriveEastWest(it) }

        val doc = OutfitLayouts.toAseprite(thing)
        assertEquals(256 to 64, doc.width to doc.height)
        assertEquals(1 + 8 + 3, doc.frames)
        assertEquals(OutfitLayouts.PART_NAMES.zip(OutfitLayouts.MASK_NAMES).flatMap { listOf(it.first, it.second) }, doc.layers.map { it.name })
        assertEquals(listOf("Idle", "Walk", "Attack"), doc.tags.map { it.name })

        val back = OutfitLayouts.fromAseprite(Aseprite.read(Aseprite.write(doc)))
        assertEquals(listOf<Int?>(FrameGroup.IDLE, FrameGroup.WALKING, null), back.frameGroups.map { it.clientType })
        thing.frameGroups.zip(back.frameGroups).forEach { (a, b) -> assertSameSprites(a, b) }
        val walk = back.frameGroups[1]
        assertEquals(walk.sprite(0, SOUTH, 0, 0, 3).transposed(), walk.sprite(0, EAST, 0, 0, 3))
        assertEquals(walk.sprite(1, NORTH, 2, 1, 5).transposed(), walk.sprite(1, WEST, 2, 1, 5))
    }
}
