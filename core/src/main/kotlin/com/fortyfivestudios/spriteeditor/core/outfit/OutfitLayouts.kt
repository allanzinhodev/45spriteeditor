package com.fortyfivestudios.spriteeditor.core.outfit

// Ported from "Montar Outfit.lua" of opentibia-tools (https://github.com/allanzinhodev/opentibia-tools),
// MIT License. Generalized to any frame count and to named frame groups. See NOTICE.md.

import com.fortyfivestudios.spriteeditor.core.format.AseDocument
import com.fortyfivestudios.spriteeditor.core.format.AseLayer
import com.fortyfivestudios.spriteeditor.core.format.AseSlice
import com.fortyfivestudios.spriteeditor.core.format.AseTag
import com.fortyfivestudios.spriteeditor.core.io.FormatException
import com.fortyfivestudios.spriteeditor.core.model.Animation
import com.fortyfivestudios.spriteeditor.core.model.FrameDuration
import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.EAST
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.NORTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.SOUTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.WEST
import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import com.fortyfivestudios.spriteeditor.core.model.Thing
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory

/** Order of the strips in an outfit sheet. */
enum class SheetOrder {
    /** For each frame, the 6 categories (the default of the sheets). */
    BY_FRAME,
    /** For each category, all the frames. */
    BY_CATEGORY,
}

/** A frame group to create on import: its name, client type and frame count. */
data class GroupSpec(val name: String, val clientType: Int?, val frames: Int)

object OutfitLayouts {
    /** Layer names of the edit file, the same as Montar Outfit.lua (it finds layers by these names). */
    val PART_NAMES = listOf("Personagem", "Addon 1", "Addon 2")
    val MASK_NAMES = listOf("Personagem - Máscara", "Addon 1 - Mascara", "Addon 2 - Mascara")
    val COLUMN_NAMES = listOf("Norte", "Sul", "Norte Montado", "Sul Montado")
    const val MASK_OPACITY = 230
    private const val IDLE_COLOR = 0x62AAE7
    private const val WALK_COLOR = 0x65C37B
    private const val OTHER_COLOR = 0xB0B0B0

    /** East = South transposed, West = North transposed, in every layer, addon, mount and frame. */
    fun deriveEastWest(group: FrameGroup) {
        if (group.patternX < 4) return
        for (f in 0 until group.frames) for (z in 0 until group.patternZ) for (y in 0 until group.patternY) for (l in 0 until group.layers) {
            group.setSprite(l, EAST, y, z, f, transposedCell(group.sprite(l, SOUTH, y, z, f), group))
            group.setSprite(l, WEST, y, z, f, transposedCell(group.sprite(l, NORTH, y, z, f), group))
        }
    }

    private fun transposedCell(src: PixelImage, group: FrameGroup) =
        if (group.spriteWidth == group.spriteHeight) src.transposed()
        else PixelImage(group.spriteWidth, group.spriteHeight).apply { copyFrom(src, 0, 0, src.width, src.height, 0, 0, transpose = true) }

    /** Default split of a sheet's frames into groups, by total frame count. */
    fun defaultGroups(totalFrames: Int): List<GroupSpec> = when (totalFrames) {
        16 -> listOf(GroupSpec("Idle", FrameGroup.IDLE, 8), GroupSpec("Walk", FrameGroup.WALKING, 8))
        9 -> listOf(GroupSpec("Idle", FrameGroup.IDLE, 1), GroupSpec("Walk", FrameGroup.WALKING, 8))
        else -> listOf(GroupSpec("Idle", FrameGroup.IDLE, totalFrames))
    }

    private fun categories(group: FrameGroup) = group.patternY * group.patternZ

    private fun checkOutfit(thing: Thing): List<FrameGroup> {
        if (thing.category != ThingCategory.OUTFIT) throw FormatException("Este layout é só para outfits")
        val groups = thing.frameGroups
        if (groups.isEmpty()) throw FormatException("O outfit não tem frame groups")
        val g0 = groups[0]
        if (groups.any { it.spriteWidth != g0.spriteWidth || it.spriteHeight != g0.spriteHeight || it.layers != g0.layers ||
                it.patternX != 4 || it.patternY != g0.patternY || it.patternZ != g0.patternZ }) {
            throw FormatException("Todos os frame groups precisam ter 4 direções e o mesmo tamanho, addons e montaria")
        }
        return groups
    }

    // ---------------------------------------------------------------- sheet

    /**
     * Sheet of 16 cells per row: strips of N, E, S, W (sprite then mask), two strips per row.
     * Frames of all groups follow each other, in group order.
     */
    fun exportSheet(thing: Thing, order: SheetOrder = SheetOrder.BY_FRAME): PixelImage {
        val groups = checkOutfit(thing)
        val g0 = groups[0]
        val cw = g0.spriteWidth; val ch = g0.spriteHeight
        val cats = categories(g0)
        val totalFrames = groups.sumOf { it.frames }
        val strips = totalFrames * cats
        val sheet = PixelImage(16 * cw, ((strips + 1) / 2) * ch)
        var frameBase = 0
        for (group in groups) {
            for (f in 0 until group.frames) for (z in 0 until group.patternZ) for (y in 0 until group.patternY)
                for (dir in 0 until 4) for (mask in 0 until group.layers) {
                    val strip = strip(frameBase + f, z * group.patternY + y, totalFrames, cats, order)
                    val (x0, y0) = cellOrigin(strip, dir, mask, cw, ch)
                    sheet.copyFrom(group.sprite(mask, dir, y, z, f), 0, 0, cw, ch, x0, y0)
                }
            frameBase += group.frames
        }
        return sheet
    }

    /**
     * Builds an outfit from a sheet. The cell is square: sheet width / 16. With [groups] null,
     * the frames are split by [defaultGroups].
     */
    fun importSheet(
        sheet: PixelImage,
        order: SheetOrder = SheetOrder.BY_FRAME,
        groups: List<GroupSpec>? = null,
        addons: Int = 3,
        mounts: Int = 2,
    ): Thing {
        if (sheet.width % 16 != 0) throw FormatException("A largura da sheet deve ser múltipla de 16 células (${sheet.width} px)")
        val cell = sheet.width / 16
        if (sheet.height % cell != 0) throw FormatException("A altura da sheet (${sheet.height}) não é múltipla da célula de $cell px")
        val cats = addons * mounts
        val strips = sheet.height / cell * 2
        val totalFrames = strips / cats
        if (totalFrames == 0) throw FormatException("A sheet não tem nenhum frame completo")
        val specs = groups ?: defaultGroups(totalFrames)
        if (specs.sumOf { it.frames } != totalFrames) throw FormatException("Os grupos somam ${specs.sumOf { it.frames }} frames, mas a sheet tem $totalFrames")

        val thing = Thing(0, ThingCategory.OUTFIT)
        var frameBase = 0
        for (spec in specs) {
            val group = FrameGroup.outfit(spec.name, spec.clientType, spec.frames, cell).let {
                if (addons == 3 && mounts == 2) it
                else FrameGroup(spec.name, spec.clientType, cell, cell, 2, 4, addons, mounts, spec.frames, it.animation)
            }
            for (f in 0 until spec.frames) for (z in 0 until mounts) for (y in 0 until addons)
                for (dir in 0 until 4) for (mask in 0 until 2) {
                    val strip = strip(frameBase + f, z * addons + y, totalFrames, cats, order)
                    val (x0, y0) = cellOrigin(strip, dir, mask, cell, cell)
                    group.setSprite(mask, dir, y, z, f, sheet.crop(x0, y0, cell, cell))
                }
            thing.frameGroups += group
            frameBase += spec.frames
        }
        return thing
    }

    private fun strip(frame: Int, category: Int, totalFrames: Int, cats: Int, order: SheetOrder) =
        if (order == SheetOrder.BY_FRAME) frame * cats + category else category * totalFrames + frame

    private fun cellOrigin(strip: Int, dir: Int, mask: Int, cw: Int, ch: Int) =
        Pair((strip % 2) * 8 * cw + dir * 2 * cw + mask * cw, (strip / 2) * ch)

    // ---------------------------------------------------------------- Aseprite edit file

    /**
     * The edit file of Montar Outfit.lua: columns Norte, Sul, Norte Montado, Sul Montado; a layer
     * for the drawing and one for the mask of each part (masks in Multiply at 90%); every frame
     * of every group in sequence, with one tag per group.
     */
    fun toAseprite(thing: Thing): AseDocument {
        val groups = checkOutfit(thing)
        val g0 = groups[0]
        val cw = g0.spriteWidth; val ch = g0.spriteHeight
        val columns = 2 * g0.patternZ
        val layers = ArrayList<AseLayer>()
        val roles = ArrayList<Pair<Int, Int>>() // (part, mask)
        for (part in 0 until g0.patternY) {
            layers += AseLayer(PART_NAMES.getOrElse(part) { "Addon $part" }); roles += part to 0
            if (g0.layers > 1) { layers += AseLayer(MASK_NAMES.getOrElse(part) { "Addon $part - Mascara" }, AseLayer.BLEND_MULTIPLY, MASK_OPACITY); roles += part to 1 }
        }
        val durations = ArrayList<Int>()
        val tags = ArrayList<AseTag>()
        for (group in groups) {
            val from = durations.size
            for (f in 0 until group.frames) durations += group.animation?.durations?.get(f)?.minimum?.takeIf { it > 0 } ?: 100
            val color = when (group.clientType) { FrameGroup.IDLE -> IDLE_COLOR; FrameGroup.WALKING -> WALK_COLOR; else -> OTHER_COLOR }
            tags += AseTag(group.name, from, durations.size - 1, color)
        }
        val slices = List(columns) { c -> AseSlice(COLUMN_NAMES.getOrElse(c) { "Coluna ${c + 1}" }, c * cw, 0, cw, ch) }
        val doc = AseDocument(columns * cw, ch, layers, durations, tags, slices, gridSize = cw)
        var frameBase = 0
        for (group in groups) {
            for (f in 0 until group.frames) roles.forEachIndexed { li, (part, mask) ->
                val canvas = PixelImage(columns * cw, ch)
                for (c in 0 until columns) {
                    val dir = if (c % 2 == 0) NORTH else SOUTH
                    canvas.copyFrom(group.sprite(mask, dir, part, c / 2, f), 0, 0, cw, ch, c * cw, 0)
                }
                if (!canvas.isEmpty()) doc.cels[li to frameBase + f] = canvas
            }
            frameBase += group.frames
        }
        return doc
    }

    /**
     * Reads an edit file back into an outfit. Groups come from the tags (Idle and Walk keep
     * their client type; other names become custom groups). East and West are derived.
     */
    fun fromAseprite(doc: AseDocument): Thing {
        val parts = PART_NAMES.indices.filter { doc.layerIndex(PART_NAMES[it]) >= 0 }
        if (parts.isEmpty()) throw FormatException("Nenhuma layer do Montar Outfit encontrada (esperado: ${PART_NAMES.joinToString()})")
        val hasMask = parts.any { doc.layerIndex(MASK_NAMES[it]) >= 0 }
        if (doc.width % 2 != 0) throw FormatException("Largura do arquivo de edição inválida: ${doc.width}")
        val ch = doc.height
        val columns = doc.width / ch
        if (columns != 2 && columns != 4) throw FormatException("O arquivo de edição deve ter 2 ou 4 colunas de ${ch}x$ch (tem ${doc.width}x${doc.height})")
        val mounts = columns / 2
        val addons = parts.max() + 1
        val tags = doc.tags.sortedBy { it.from }.ifEmpty { listOf(AseTag("Idle", 0, doc.frames - 1, IDLE_COLOR)) }

        val thing = Thing(0, ThingCategory.OUTFIT)
        for (tag in tags) {
            val clientType = when (tag.name.lowercase()) { "idle" -> FrameGroup.IDLE; "walk", "walking" -> FrameGroup.WALKING; else -> null }
            val frames = tag.to - tag.from + 1
            val durations = (tag.from..tag.to).map { doc.frameDurations[it] }
            val group = FrameGroup(
                tag.name, clientType, ch, ch, if (hasMask) 2 else 1, 4, addons, mounts, frames,
                if (frames > 1) Animation(durations = durations.map { FrameDuration(it, it) }) else null,
            )
            for (f in 0 until frames) for (part in parts) for (mask in 0 until group.layers) {
                val li = doc.layerIndex(if (mask == 0) PART_NAMES[part] else MASK_NAMES[part])
                val canvas = doc.cel(li, tag.from + f) ?: continue
                for (c in 0 until columns) {
                    val dir = if (c % 2 == 0) NORTH else SOUTH
                    group.setSprite(mask, dir, part, c / 2, f, canvas.crop(c * ch, 0, ch, ch))
                }
            }
            deriveEastWest(group)
            thing.frameGroups += group
        }
        return thing
    }
}
