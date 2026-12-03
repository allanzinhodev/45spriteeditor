package com.fortyfivestudios.spriteeditor.core.outfit

import com.fortyfivestudios.spriteeditor.core.format.AecCodec
import com.fortyfivestudios.spriteeditor.core.format.Aseprite
import com.fortyfivestudios.spriteeditor.core.format.ObdCodec
import com.fortyfivestudios.spriteeditor.core.format.randomOutfit
import com.fortyfivestudios.spriteeditor.core.io.Png
import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import java.io.File
import kotlin.test.Test

/**
 * Writes sample files to core/build/samples, for checks with other programs
 * (Aseprite with Montar Outfit.lua, ObjectBuilder, Assets Editor).
 */
class SampleFilesTest {
    @Test
    fun writeSamples() {
        val dir = File("build/samples").apply { mkdirs() }
        val source = randomOutfit(11)
        val thing = source.apply {
            val walk = frameGroups[1]
            frameGroups.clear()
            for ((name, type) in listOf("Idle" to FrameGroup.IDLE, "Walk" to FrameGroup.WALKING)) {
                frameGroups += FrameGroup.outfit(name, type, 8).also { g -> for (i in g.sprites.indices) g.sprites[i] = walk.sprites[i] }
            }
            frameGroups.forEach { OutfitLayouts.deriveEastWest(it) }
        }
        File(dir, "outfit_edicao.aseprite").writeBytes(Aseprite.write(OutfitLayouts.toAseprite(thing)))
        File(dir, "outfit_sheet.png").writeBytes(Png.encode(OutfitLayouts.exportSheet(thing)))
        File(dir, "outfit.obd").writeBytes(ObdCodec.write(thing))
        File(dir, "outfit.aec").writeBytes(AecCodec.write(thing))
    }
}
