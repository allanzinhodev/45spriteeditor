package com.fortyfivestudios.spriteeditor.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.fortyfivestudios.spriteeditor.EditorState
import com.fortyfivestudios.spriteeditor.core.editor.Tool
import com.fortyfivestudios.spriteeditor.core.model.PixelImage
import kotlin.math.floor
import kotlin.math.min

/** Where the cell is drawn: top-left corner and size of one sprite pixel, in screen pixels. */
private data class Placement(val origin: Offset, val scale: Float)

private fun placement(state: EditorState, view: Size, w: Int, h: Int): Placement {
    val fit = min(view.width / w, view.height / h) * 0.9f
    val scale = maxOf(1f, fit * state.zoom)
    val origin = Offset((view.width - w * scale) / 2f, (view.height - h * scale) / 2f) + state.pan
    return Placement(origin, scale)
}

/**
 * The sprite cell being edited. Stylus draws (its eraser end erases). A finger draws until a
 * stylus has been seen. Two fingers zoom and pan, and cancel a stroke they interrupt.
 */
@Composable
fun PixelCanvas(state: EditorState, modifier: Modifier = Modifier) {
    val bitmaps = remember { HashMap<String, Bitmap>() }
    fun bitmapOf(role: String, img: PixelImage): Bitmap {
        val bmp = bitmaps[role]?.takeIf { it.width == img.width && it.height == img.height }
            ?: Bitmap.createBitmap(img.width, img.height, Bitmap.Config.ARGB_8888).also { bitmaps[role] = it }
        bmp.setPixels(img.pixels, 0, img.width, 0, 0, img.width, img.height)
        return bmp
    }

    Canvas(
        modifier.fillMaxSize().pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val img = state.editor.image
                fun pixelAt(pos: Offset): Pair<Int, Int> {
                    val p = placement(state, Size(size.width.toFloat(), size.height.toFloat()), img.width, img.height)
                    return floor((pos.x - p.origin.x) / p.scale).toInt() to floor((pos.y - p.origin.y) / p.scale).toInt()
                }
                val isStylus = down.type == PointerType.Stylus || down.type == PointerType.Eraser
                if (isStylus) state.stylusSeen = true
                var drawing = false
                if (isStylus || !state.stylusSeen) {
                    val (x, y) = pixelAt(down.position)
                    val tool = if (down.type == PointerType.Eraser) Tool.ERASER else state.tool
                    when (tool) {
                        Tool.PENCIL, Tool.ERASER -> drawing = state.editor.beginStroke(tool, state.color, x, y)
                        Tool.BUCKET -> state.editor.fill(x, y, state.color)
                        Tool.EYEDROPPER -> state.editor.pick(x, y)?.let { state.color = it }
                    }
                    state.changed()
                }
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size >= 2) {
                        if (drawing) { state.editor.cancelStroke(); drawing = false }
                        state.zoom = (state.zoom * event.calculateZoom()).coerceIn(0.25f, 40f)
                        state.pan += event.calculatePan()
                        event.changes.forEach { it.consume() }
                        state.changed()
                        continue
                    }
                    // The pointer that started the stroke, including its last event (the lift).
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (drawing && change != null) {
                        change.historical.forEach { h -> val (x, y) = pixelAt(h.position); state.editor.moveStroke(x, y) }
                        val (x, y) = pixelAt(change.position)
                        state.editor.moveStroke(x, y)
                        change.consume()
                        state.changed()
                    }
                    if (pressed.isEmpty()) break
                }
                if (drawing) { state.editor.endStroke(); state.changed() }
            }
        }
    ) {
        state.tick // redraw on every change
        val editor = state.editor
        val img = editor.image
        val p = placement(state, size, img.width, img.height)
        val dst = IntSize((img.width * p.scale).toInt(), (img.height * p.scale).toInt())
        val at = IntOffset(p.origin.x.toInt(), p.origin.y.toInt())
        checkerboard(at, dst, p.scale)

        val c = editor.cell
        if (state.showReference) {
            // Under an addon, the base outfit; under a mask, its drawing.
            val g = editor.group
            if (c.y > 0) drawImage(bitmapOf("base", g.sprite(0, c.x, 0, c.z, c.frame)).asImageBitmap(), dstOffset = at, dstSize = dst, alpha = 0.35f, filterQuality = FilterQuality.None)
            if (c.layer > 0) drawImage(bitmapOf("drawing", g.sprite(0, c.x, c.y, c.z, c.frame)).asImageBitmap(), dstOffset = at, dstSize = dst, alpha = 0.6f, filterQuality = FilterQuality.None)
        }
        drawImage(bitmapOf("cell", img).asImageBitmap(), dstOffset = at, dstSize = dst, alpha = if (c.layer > 0 && state.showReference) 0.75f else 1f, filterQuality = FilterQuality.None)
        if (p.scale >= 8f) grid(at, img.width, img.height, p.scale)
        drawRect(Color(0x66FFFFFF), topLeft = Offset(at.x.toFloat(), at.y.toFloat()), size = Size(dst.width.toFloat(), dst.height.toFloat()), style = Stroke(1f))
    }
}

private fun DrawScope.checkerboard(at: IntOffset, dst: IntSize, scale: Float) {
    val step = maxOf(scale * 4f, 8f)
    val cols = (dst.width / step).toInt() + 1
    val rows = (dst.height / step).toInt() + 1
    drawRect(Color(0xFF3A3A3A), Offset(at.x.toFloat(), at.y.toFloat()), Size(dst.width.toFloat(), dst.height.toFloat()))
    for (r in 0 until rows) for (col in 0 until cols) {
        if ((r + col) % 2 == 0) continue
        val x = at.x + col * step; val y = at.y + r * step
        val w = minOf(step, at.x + dst.width - x); val h = minOf(step, at.y + dst.height - y)
        if (w > 0 && h > 0) drawRect(Color(0xFF4A4A4A), Offset(x, y), Size(w, h))
    }
}

private fun DrawScope.grid(at: IntOffset, w: Int, h: Int, scale: Float) {
    val color = Color(0x22FFFFFF)
    for (i in 0..w) drawLine(color, Offset(at.x + i * scale, at.y.toFloat()), Offset(at.x + i * scale, at.y + h * scale))
    for (j in 0..h) drawLine(color, Offset(at.x.toFloat(), at.y + j * scale), Offset(at.x + w * scale, at.y + j * scale))
}
