package com.fortyfivestudios.spriteeditor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.fortyfivestudios.spriteeditor.core.editor.CellRef
import com.fortyfivestudios.spriteeditor.core.editor.Editor
import com.fortyfivestudios.spriteeditor.core.editor.Tool
import com.fortyfivestudios.spriteeditor.core.model.ThingCategory

/** UI state of the editor screen. Pixel changes live in [editor]; [tick] tells Compose to redraw. */
class EditorState {
    var document by mutableStateOf(OpenedDocument(Documents.newOutfit(), "outfit"))
        private set
    var editor by mutableStateOf(Editor(document.thing))
        private set

    var tool by mutableStateOf(Tool.PENCIL)
    var color by mutableIntStateOf(0xFF000000.toInt())
    var showReference by mutableStateOf(true)

    /** Zoom relative to "fit to screen", and pan in screen pixels. */
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)

    /** Once a stylus is used, fingers stop drawing (palm rejection). */
    var stylusSeen by mutableStateOf(false)

    var tick by mutableLongStateOf(0L)
        private set

    fun changed() { tick = editor.revision + tick + 1 }

    val isOutfit get() = editor.thing.category == ThingCategory.OUTFIT

    fun load(doc: OpenedDocument) {
        document = doc
        editor = Editor(doc.thing).also {
            if (it.derivedDirections && !Documents.eastWestAreDerived(doc.thing)) it.derivedDirections = false
        }
        zoom = 1f
        pan = Offset.Zero
        changed()
    }

    fun select(transform: CellRef.() -> CellRef) {
        editor.cell = editor.cell.transform()
        changed()
    }

    fun setDerived(on: Boolean) {
        editor.derivedDirections = on
        if (on) editor.deriveAll()
        changed()
    }

    fun undo() { editor.undo(); changed() }
    fun redo() { editor.redo(); changed() }
}
