package com.fortyfivestudios.spriteeditor

import com.fortyfivestudios.spriteeditor.core.format.AecCodec
import com.fortyfivestudios.spriteeditor.core.format.Aseprite
import com.fortyfivestudios.spriteeditor.core.format.ObdCodec
import com.fortyfivestudios.spriteeditor.core.io.FormatException
import com.fortyfivestudios.spriteeditor.core.io.Png
import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.EAST
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.NORTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.SOUTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.WEST
import com.fortyfivestudios.spriteeditor.core.model.Thing
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory
import com.fortyfivestudios.spriteeditor.core.outfit.OutfitLayouts

enum class SaveFormat(val label: String, val extension: String, val mime: String) {
    OBD("ObjectBuilder (.obd)", "obd", "application/octet-stream"),
    AEC("Assets Editor (.aec)", "aec", "application/octet-stream"),
    ASEPRITE("Aseprite (.aseprite)", "aseprite", "application/octet-stream"),
    SHEET("Spritesheet (.png)", "png", "image/png"),
}

/** A document opened from a file: the thing, plus the other objects of an .aec, kept for saving. */
class OpenedDocument(val thing: Thing, val name: String, val aec: AecCodec.AecFile? = null, val note: String? = null)

object Documents {
    fun newOutfit(): Thing = Thing(1, ThingCategory.OUTFIT, mutableListOf(
        FrameGroup.outfit("Idle", FrameGroup.IDLE, 8),
        FrameGroup.outfit("Walk", FrameGroup.WALKING, 8),
    ))

    fun open(bytes: ByteArray, fileName: String): OpenedDocument {
        val name = fileName.substringBeforeLast('.')
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "obd" -> OpenedDocument(ObdCodec.read(bytes).thing, name)
            "aec" -> {
                val file = AecCodec.read(bytes)
                val thing = file.things.firstOrNull { it.category == ThingCategory.OUTFIT } ?: file.things.firstOrNull()
                    ?: throw FormatException("O arquivo .aec não tem objetos")
                val note = if (file.things.size > 1) "O arquivo tem ${file.things.size} objetos; editando o ${thing.category.label()} ${thing.id}" else null
                OpenedDocument(thing, name, file, note)
            }
            "aseprite", "ase" -> OpenedDocument(OutfitLayouts.fromAseprite(Aseprite.read(bytes)), name)
            "png" -> OpenedDocument(OutfitLayouts.importSheet(Png.decode(bytes)), name)
            else -> throw FormatException("Formato não suportado: $fileName (use .obd, .aec, .aseprite ou .png)")
        }
    }

    /** Bytes to save, and a warning about what the format leaves out. */
    fun save(doc: OpenedDocument, format: SaveFormat): Pair<ByteArray, String?> {
        val thing = doc.thing
        val custom = thing.frameGroups.filter { it.clientType == null }.map { it.name }
        val dropped = if (custom.isNotEmpty() && (format == SaveFormat.OBD || format == SaveFormat.AEC))
            "Grupos fora do arquivo (o formato só aceita Idle e Walk): ${custom.joinToString()}" else null
        val bytes = when (format) {
            SaveFormat.OBD -> ObdCodec.write(thing)
            SaveFormat.AEC -> {
                val others = doc.aec?.things?.filter { it !== thing } ?: emptyList()
                AecCodec.write(AecCodec.AecFile(others + thing, doc.aec?.extra ?: emptyList()))
            }
            SaveFormat.ASEPRITE -> Aseprite.write(OutfitLayouts.toAseprite(thing))
            SaveFormat.SHEET -> Png.encode(OutfitLayouts.exportSheet(thing))
        }
        return bytes to dropped
    }

    /** True when East and West of every group are South and North transposed. */
    fun eastWestAreDerived(thing: Thing): Boolean = thing.frameGroups.all { g ->
        g.patternX == 4 && (0 until g.frames).all { f -> (0 until g.patternZ).all { z -> (0 until g.patternY).all { y -> (0 until g.layers).all { l ->
            g.sprite(l, EAST, y, z, f) == g.sprite(l, SOUTH, y, z, f).transposed() &&
                g.sprite(l, WEST, y, z, f) == g.sprite(l, NORTH, y, z, f).transposed()
        } } } }
    }
}

fun ThingCategory.label() = when (this) {
    ThingCategory.ITEM -> "item"
    ThingCategory.OUTFIT -> "outfit"
    ThingCategory.EFFECT -> "efeito"
    ThingCategory.MISSILE -> "míssil"
}
