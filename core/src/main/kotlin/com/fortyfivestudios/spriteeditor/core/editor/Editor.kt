package com.fortyfivestudios.spriteeditor.core.editor

import com.fortyfivestudios.spriteeditor.core.model.FrameGroup
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.EAST
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.NORTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.SOUTH
import com.fortyfivestudios.spriteeditor.core.model.OutfitPattern.WEST
import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import com.fortyfivestudios.spriteeditor.core.model.Thing
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory
import com.fortyfivestudios.spriteeditor.core.outfit.MaskGenerator
import com.fortyfivestudios.spriteeditor.core.outfit.OutfitLayouts

/** Which sprite cell is being edited: frame group, then the sprite index inside it. */
data class CellRef(val group: Int, val layer: Int, val x: Int, val y: Int, val z: Int, val frame: Int)

enum class Tool { PENCIL, ERASER, BUCKET, EYEDROPPER }

/** The pixels of [rect] (x, y, w, h) in [cell], before and after a change. */
class Patch(val label: String, val cell: CellRef, val rect: IntArray, val before: IntArray, val after: IntArray) {
    val bytes get() = (before.size + after.size) * 4L
}

/** One undo step: one patch for a stroke, several for an operation over many cells. */
class Step(val label: String, val patches: List<Patch>) {
    val bytes get() = patches.sumOf { it.bytes }
}

/** Which cells Gerar Máscara changes: always the current part, every direction and mount. */
enum class MaskScope { FRAME, GROUP, ALL_GROUPS }

/**
 * Editing session of one thing. Strokes change one sprite cell and become one undo step each.
 * With [derivedDirections] on (outfits), East and West follow South and North: they are
 * rebuilt after every change, and only North and South are edited.
 */
class Editor(val thing: Thing, private val historyLimitBytes: Long = 64L * 1024 * 1024) {
    var cell = CellRef(0, 0, if (thing.category == ThingCategory.OUTFIT) SOUTH else 0, 0, 0, 0)
        set(value) { field = clamp(value) }

    var derivedDirections = thing.category == ThingCategory.OUTFIT && thing.frameGroups.all { it.patternX == 4 }

    /** Increases on every change of pixels, so a UI knows when to redraw. */
    var revision = 0L
        private set

    private val undo = ArrayDeque<Step>()
    private val redo = ArrayDeque<Step>()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    val group: FrameGroup get() = thing.frameGroups[cell.group]
    val image: PixelImage get() = group.sprite(cell.layer, cell.x, cell.y, cell.z, cell.frame)

    fun isDerived(direction: Int) = derivedDirections && (direction == EAST || direction == WEST)

    private fun clamp(c: CellRef): CellRef {
        val g = thing.frameGroups[c.group.coerceIn(0, thing.frameGroups.size - 1)]
        return CellRef(
            c.group.coerceIn(0, thing.frameGroups.size - 1),
            c.layer.coerceIn(0, g.layers - 1), c.x.coerceIn(0, g.patternX - 1), c.y.coerceIn(0, g.patternY - 1),
            c.z.coerceIn(0, g.patternZ - 1), c.frame.coerceIn(0, g.frames - 1),
        )
    }

    // ------------------------------------------------------------ strokes

    private var stroke: Stroke? = null

    private class Stroke(val tool: Tool, val color: Int, val cell: CellRef, val before: PixelImage) {
        var lastX = Int.MIN_VALUE
        var lastY = Int.MIN_VALUE
        var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
        fun touch(x: Int, y: Int) {
            if (x < minX) minX = x; if (y < minY) minY = y; if (x > maxX) maxX = x; if (y > maxY) maxY = y
        }
    }

    /** Starts a pencil or eraser stroke at pixel (x, y). Returns false if the cell is read-only. */
    fun beginStroke(tool: Tool, color: Int, x: Int, y: Int): Boolean {
        require(tool == Tool.PENCIL || tool == Tool.ERASER)
        if (isDerived(cell.x)) return false
        stroke = Stroke(tool, if (tool == Tool.ERASER) 0 else color, cell, image.copy())
        moveStroke(x, y)
        return true
    }

    /** Continues the stroke with a straight line from the last point, so fast moves leave no gaps. */
    fun moveStroke(x: Int, y: Int) {
        val s = stroke ?: return
        val img = image
        if (s.lastX == Int.MIN_VALUE) plot(s, img, x, y)
        else line(s.lastX, s.lastY, x, y) { px, py -> plot(s, img, px, py) }
        s.lastX = x; s.lastY = y
        revision++
    }

    private fun plot(s: Stroke, img: PixelImage, x: Int, y: Int) {
        if (!img.contains(x, y)) return
        img[x, y] = s.color
        s.touch(x, y)
    }

    fun endStroke() {
        val s = stroke ?: return
        stroke = null
        if (s.maxX < 0) return
        val rect = intArrayOf(s.minX, s.minY, s.maxX - s.minX + 1, s.maxY - s.minY + 1)
        record(Patch(if (s.tool == Tool.ERASER) "Borracha" else "Lápis", s.cell, rect, region(s.before, rect), region(image, rect)))
    }

    /** Drops the stroke in progress (for example when a second finger starts a gesture). */
    fun cancelStroke() {
        val s = stroke ?: return
        stroke = null
        val target = group.sprite(s.cell.layer, s.cell.x, s.cell.y, s.cell.z, s.cell.frame)
        System.arraycopy(s.before.pixels, 0, target.pixels, 0, target.pixels.size)
        revision++
    }

    /** Fills the area of the same color as (x, y), 4-connected. */
    fun fill(x: Int, y: Int, color: Int) {
        val img = image
        if (isDerived(cell.x) || !img.contains(x, y)) return
        val target = img[x, y]
        if (target == color) return
        val before = img.copy()
        var minX = x; var minY = y; var maxX = x; var maxY = y
        val stack = ArrayDeque<Int>()
        stack.addLast(y * img.width + x)
        while (stack.isNotEmpty()) {
            val p = stack.removeLast()
            val px = p % img.width; val py = p / img.width
            if (img.pixels[p] != target) continue
            img.pixels[p] = color
            if (px < minX) minX = px; if (py < minY) minY = py; if (px > maxX) maxX = px; if (py > maxY) maxY = py
            if (px > 0) stack.addLast(p - 1)
            if (px < img.width - 1) stack.addLast(p + 1)
            if (py > 0) stack.addLast(p - img.width)
            if (py < img.height - 1) stack.addLast(p + img.width)
        }
        val rect = intArrayOf(minX, minY, maxX - minX + 1, maxY - minY + 1)
        record(Patch("Balde", cell, rect, region(before, rect), region(img, rect)))
    }

    fun pick(x: Int, y: Int): Int? = image.takeIf { it.contains(x, y) }?.get(x, y)

    // ------------------------------------------------------------ mask

    /** Drawing cells (layer 0) that Gerar Máscara changes for [scope]; derived directions follow. */
    fun maskCells(scope: MaskScope): List<CellRef> {
        val c = cell
        val groups = if (scope == MaskScope.ALL_GROUPS) thing.frameGroups.indices else listOf(c.group)
        return groups.flatMap { gi ->
            val g = thing.frameGroups[gi]
            if (g.layers < 2 || c.y >= g.patternY) return@flatMap emptyList()
            val frames = if (scope == MaskScope.FRAME) listOf(c.frame.coerceAtMost(g.frames - 1)) else (0 until g.frames).toList()
            frames.flatMap { f ->
                (0 until g.patternZ).flatMap { z ->
                    (0 until g.patternX).filter { !(derivedDirections && g.patternX == 4 && (it == EAST || it == WEST)) }
                        .map { x -> CellRef(gi, 0, x, c.y, z, f) }
                }
            }
        }
    }

    /** Colors of the drawing in [scope], most used first: the choices for Gerar Máscara. */
    fun maskColors(scope: MaskScope): List<Int> = MaskGenerator.colorsOf(maskCells(scope).map { spriteOf(it) })

    /** Gerar Máscara over [scope], as one undo step. Returns the number of pixels changed. */
    fun generateMask(colors: Set<Int>, maskColor: Int, amount: Float, scope: MaskScope): Int {
        val patches = ArrayList<Patch>()
        var hits = 0
        for (dc in maskCells(scope)) {
            val mc = dc.copy(layer = 1)
            val drawing = spriteOf(dc); val mask = spriteOf(mc)
            val drawingBefore = drawing.copy(); val maskBefore = mask.copy()
            val n = MaskGenerator.apply(drawing, mask, colors, maskColor, amount)
            if (n == 0) continue
            hits += n
            diff("Gerar máscara", dc, drawingBefore, drawing)?.let(patches::add)
            diff("Gerar máscara", mc, maskBefore, mask)?.let(patches::add)
        }
        if (patches.isNotEmpty()) record(Step("Gerar máscara", patches))
        return hits
    }

    private fun spriteOf(c: CellRef) = thing.frameGroups[c.group].sprite(c.layer, c.x, c.y, c.z, c.frame)

    // ------------------------------------------------------------ undo

    private fun record(patch: Patch) = record(Step(patch.label, listOf(patch)))

    private fun record(step: Step) {
        undo.addLast(step)
        redo.clear()
        var total = undo.sumOf { it.bytes }
        while (total > historyLimitBytes && undo.size > 1) total -= undo.removeFirst().bytes
        step.patches.forEach { afterChange(it.cell) }
    }

    fun undo() {
        val s = undo.removeLastOrNull() ?: return
        apply(s, before = true)
        redo.addLast(s)
    }

    fun redo() {
        val s = redo.removeLastOrNull() ?: return
        apply(s, before = false)
        undo.addLast(s)
    }

    /** Puts back one side of [s]. Shows the changed cell, unless the current one is among them. */
    private fun apply(s: Step, before: Boolean) {
        for (p in s.patches) {
            val img = spriteOf(p.cell)
            val pixels = if (before) p.before else p.after
            val (rx, ry, rw, rh) = p.rect.toList()
            for (j in 0 until rh) System.arraycopy(pixels, j * rw, img.pixels, (ry + j) * img.width + rx, rw)
            afterChange(p.cell)
        }
        if (s.patches.none { it.cell == cell }) cell = s.patches.first().cell
    }

    private fun afterChange(c: CellRef) {
        if (derivedDirections && (c.x == NORTH || c.x == SOUTH)) {
            val g = thing.frameGroups[c.group]
            val src = g.sprite(c.layer, c.x, c.y, c.z, c.frame)
            val derived = if (g.spriteWidth == g.spriteHeight) src.transposed()
            else PixelImage(g.spriteWidth, g.spriteHeight).apply { copyFrom(src, 0, 0, src.width, src.height, 0, 0, transpose = true) }
            g.setSprite(c.layer, if (c.x == SOUTH) EAST else WEST, c.y, c.z, c.frame, derived)
        }
        revision++
    }

    /** Rebuilds East and West of every group, for example after turning [derivedDirections] on. */
    fun deriveAll() {
        thing.frameGroups.forEach { OutfitLayouts.deriveEastWest(it) }
        revision++
    }

    companion object {
        /** A patch over the bounding box of what differs, or null if nothing does. */
        private fun diff(label: String, cell: CellRef, before: PixelImage, after: PixelImage): Patch? {
            var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
            for (y in 0 until after.height) for (x in 0 until after.width) {
                val i = y * after.width + x
                if (before.pixels[i] == after.pixels[i]) continue
                if (x < minX) minX = x; if (y < minY) minY = y; if (x > maxX) maxX = x; if (y > maxY) maxY = y
            }
            if (maxX < 0) return null
            val rect = intArrayOf(minX, minY, maxX - minX + 1, maxY - minY + 1)
            return Patch(label, cell, rect, region(before, rect), region(after, rect))
        }

        private fun region(img: PixelImage, rect: IntArray): IntArray {
            val (x, y, w, h) = rect.toList()
            val out = IntArray(w * h)
            for (j in 0 until h) System.arraycopy(img.pixels, (y + j) * img.width + x, out, j * w, w)
            return out
        }

        /** Bresenham line, both ends included. */
        inline fun line(x0: Int, y0: Int, x1: Int, y1: Int, plot: (Int, Int) -> Unit) {
            var x = x0; var y = y0
            val dx = kotlin.math.abs(x1 - x0); val dy = -kotlin.math.abs(y1 - y0)
            val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
            var err = dx + dy
            while (true) {
                plot(x, y)
                if (x == x1 && y == y1) return
                val e2 = 2 * err
                if (e2 >= dy) { err += dy; x += sx }
                if (e2 <= dx) { err += dx; y += sy }
            }
        }
    }
}
