package com.fortyfivestudios.spriteeditor.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fortyfivestudios.spriteeditor.Documents
import com.fortyfivestudios.spriteeditor.EditorState
import com.fortyfivestudios.spriteeditor.OpenedDocument
import com.fortyfivestudios.spriteeditor.SaveFormat
import com.fortyfivestudios.spriteeditor.core.editor.Tool
import com.fortyfivestudios.spriteeditor.core.outfit.OutfitLayouts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EditorScreen(state: EditorState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var pendingFormat by remember { mutableStateOf(SaveFormat.OBD) }
    var showMask by remember { mutableStateOf(false) }

    fun report(message: String?) { if (message != null) scope.launch { snackbar.showSnackbar(message) } }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val doc = withContext(Dispatchers.IO) {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    } ?: uri.lastPathSegment ?: "arquivo"
                    val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    Documents.open(bytes, name)
                }
                state.load(doc)
                report(doc.note ?: "Aberto: ${doc.name}")
            } catch (e: Exception) {
                report("Não foi possível abrir: ${e.message}")
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val warning = withContext(Dispatchers.IO) {
                    val (bytes, warning) = Documents.save(state.document, pendingFormat)
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
                    warning
                }
                report(warning ?: "Salvo como ${pendingFormat.label}")
            } catch (e: Exception) {
                report("Não foi possível salvar: ${e.message}")
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TopBar(
                state,
                onNew = { state.load(OpenedDocument(Documents.newOutfit(), "outfit")) },
                onOpen = { openLauncher.launch(arrayOf("*/*")) },
                onSave = { format -> pendingFormat = format; saveLauncher.launch("${state.document.name}.${format.extension}") },
            )
            HorizontalDivider()
            Row(Modifier.fillMaxSize()) {
                ToolPanel(state, onMask = { showMask = true }, Modifier.width(132.dp).fillMaxHeight())
                Box(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF202124))) { PixelCanvas(state) }
                Navigator(state, Modifier.width(260.dp).fillMaxHeight())
            }
        }
    }
    if (showMask) MaskDialog(state, onDismiss = { showMask = false }, onDone = { showMask = false; report(it) })
}

@Composable
private fun TopBar(state: EditorState, onNew: () -> Unit, onOpen: () -> Unit, onSave: (SaveFormat) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    state.tick
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("45 Sprite Editor", fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 16.dp))
        TextButton(onClick = onNew) { Text("Novo outfit") }
        TextButton(onClick = onOpen) { Text("Abrir") }
        Box {
            TextButton(onClick = { menu = true }) { Text("Salvar como…") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                SaveFormat.entries.forEach { f ->
                    DropdownMenuItem(text = { Text(f.label) }, onClick = { menu = false; onSave(f) })
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(state.document.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 12.dp))
        TextButton(onClick = { state.undo() }, enabled = state.editor.canUndo) { Text("Desfazer") }
        TextButton(onClick = { state.redo() }, enabled = state.editor.canRedo) { Text("Refazer") }
        TextButton(onClick = { state.zoom = 1f; state.pan = androidx.compose.ui.geometry.Offset.Zero }) { Text("Ajustar") }
    }
}

private val TOOLS = listOf(Tool.PENCIL to "Lápis", Tool.ERASER to "Borracha", Tool.BUCKET to "Balde", Tool.EYEDROPPER to "Conta-gotas")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolPanel(state: EditorState, onMask: () -> Unit, modifier: Modifier) {
    state.tick
    Column(modifier.verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TOOLS.forEach { (tool, label) ->
            FilterChip(selected = state.tool == tool, onClick = { state.tool = tool }, label = { Text(label) }, modifier = Modifier.fillMaxWidth())
        }
        if (state.isOutfit && state.editor.group.layers > 1) {
            OutlinedButton(onClick = onMask, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(4.dp)) { Text("Gerar máscara") }
        }
        HorizontalDivider()
        Text("Cor", style = MaterialTheme.typography.labelMedium)
        Box(Modifier.fillMaxWidth().height(36.dp).background(Color(state.color), RoundedCornerShape(6.dp)).border(1.dp, Color.Gray, RoundedCornerShape(6.dp)))
        Text("Máscara", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MASK_COLORS.forEach { Swatch(it, state) }
        }
        Text("Paleta", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PALETTE.forEach { Swatch(it, state) }
        }
    }
}

@Composable
private fun Swatch(argb: Int, state: EditorState) {
    val selected = state.color == argb
    Box(
        Modifier.size(24.dp).background(Color(argb), RoundedCornerShape(4.dp))
            .border(if (selected) 2.dp else 1.dp, if (selected) Color.White else Color.DarkGray, RoundedCornerShape(4.dp))
            .clickable { state.color = argb }
    )
}

private val MASK_COLORS = listOf(0xFFFFFF00, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF).map { it.toInt() }

/** Grays plus 12 hues in 3 values. */
private val PALETTE: List<Int> = buildList {
    for (i in 0 until 8) { val v = i * 255 / 7; add((0xFF shl 24) or (v shl 16) or (v shl 8) or v) }
    for (value in listOf(0.45f, 0.75f, 1f)) for (h in 0 until 12) add(android.graphics.Color.HSVToColor(floatArrayOf(h * 30f, if (value == 1f) 0.55f else 0.8f, value)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Navigator(state: EditorState, modifier: Modifier) {
    state.tick
    val editor = state.editor
    val c = editor.cell
    val g = editor.group
    val outfit = state.isOutfit
    Surface(modifier, tonalElevation = 1.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (outfit && g.layers > 1) {
                Section("Preview")
                OutfitPreview(state)
                HorizontalDivider()
            }
            Section("Animação")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                editor.thing.frameGroups.forEachIndexed { i, group ->
                    FilterChip(selected = c.group == i, onClick = { state.select { copy(group = i) } }, label = { Text("${group.name} (${group.frames})") })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { state.select { copy(frame = (frame - 1 + g.frames) % g.frames) } }) { Text("◀") }
                Text("Frame ${c.frame + 1} de ${g.frames}", modifier = Modifier.weight(1f))
                TextButton(onClick = { state.select { copy(frame = (frame + 1) % g.frames) } }) { Text("▶") }
            }

            if (g.patternX > 1) {
                Section(if (outfit) "Direção" else "Padrão X")
                val names = if (outfit && g.patternX == 4) listOf("Norte", "Leste", "Sul", "Oeste") else List(g.patternX) { "${it + 1}" }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    names.forEachIndexed { i, n ->
                        val derived = editor.isDerived(i)
                        FilterChip(selected = c.x == i, onClick = { state.select { copy(x = i) } }, label = { Text(if (derived) "$n (auto)" else n) })
                    }
                }
                if (outfit && g.patternX == 4) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Leste e Oeste automáticos", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = editor.derivedDirections, onCheckedChange = { state.setDerived(it) })
                    }
                }
            }
            if (g.patternY > 1) {
                Section(if (outfit) "Parte" else "Padrão Y")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until g.patternY) {
                        val n = if (outfit) OutfitLayouts.PART_NAMES.getOrElse(i) { "Addon $i" } else "${i + 1}"
                        FilterChip(selected = c.y == i, onClick = { state.select { copy(y = i) } }, label = { Text(n) })
                    }
                }
            }
            if (g.patternZ > 1) {
                Section(if (outfit) "Montaria" else "Padrão Z")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until g.patternZ) {
                        val n = if (outfit) (if (i == 0) "A pé" else "Montado") else "${i + 1}"
                        FilterChip(selected = c.z == i, onClick = { state.select { copy(z = i) } }, label = { Text(n) })
                    }
                }
            }
            if (g.layers > 1) {
                Section("Camada")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until g.layers) {
                        val n = if (outfit) (if (i == 0) "Desenho" else "Máscara") else "${i + 1}"
                        FilterChip(selected = c.layer == i, onClick = { state.select { copy(layer = i) } }, label = { Text(n) })
                    }
                }
            }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mostrar referência", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Switch(checked = state.showReference, onCheckedChange = { state.showReference = it; state.changed() })
            }
            Text(
                "${editor.thing.category.name.lowercase()} ${editor.thing.id} · sprite ${g.spriteWidth}×${g.spriteHeight}" +
                    if (state.stylusSeen) " · caneta detectada: dedo não desenha" else "",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray,
            )
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
}
