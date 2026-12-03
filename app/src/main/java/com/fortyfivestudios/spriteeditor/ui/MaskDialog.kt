package com.fortyfivestudios.spriteeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.fortyfivestudios.spriteeditor.EditorState
import com.fortyfivestudios.spriteeditor.core.editor.MaskScope
import com.fortyfivestudios.spriteeditor.core.outfit.MaskGenerator
import com.fortyfivestudios.spriteeditor.core.outfit.OutfitLayouts

private val SCOPES = listOf(MaskScope.FRAME to "Frame atual", MaskScope.GROUP to "Animação inteira", MaskScope.ALL_GROUPS to "Todas as animações")

/** Gerar Máscara: choose colors of the drawing, the mask color and how much lighter the gray gets. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaskDialog(state: EditorState, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val editor = state.editor
    var scope by remember { mutableStateOf(MaskScope.GROUP) }
    val colors = remember(scope, state.tick) { editor.maskColors(scope).take(96) }
    var picked by remember { mutableStateOf(if (state.color in colors) setOf(state.color) else emptySet()) }
    var maskIndex by remember { mutableIntStateOf(0) }
    var lighten by remember { mutableFloatStateOf(10f) }
    val part = OutfitLayouts.PART_NAMES.getOrElse(editor.cell.y) { "Addon ${editor.cell.y}" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gerar máscara · $part") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Onde", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SCOPES.forEach { (s, label) -> FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(label) }) }
                }
                Text(
                    "Todas as direções e montarias da parte atual. Cores escolhidas: ${picked.size}",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray,
                )
                Text("Cores do desenho", style = MaterialTheme.typography.labelLarge)
                if (colors.isEmpty()) Text("O desenho está vazio aqui.", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    colors.forEach { argb ->
                        val on = argb in picked
                        Box(
                            Modifier.size(28.dp).background(Color(argb), RoundedCornerShape(4.dp))
                                .border(if (on) 3.dp else 1.dp, if (on) Color.White else Color.DarkGray, RoundedCornerShape(4.dp))
                                .clickable { picked = if (on) picked - argb else picked + argb }
                        )
                    }
                }
                Text("Cor da máscara", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MaskGenerator.MASK_COLORS.forEachIndexed { i, (name, argb) ->
                        FilterChip(
                            selected = maskIndex == i, onClick = { maskIndex = i },
                            leadingIcon = { Box(Modifier.size(14.dp).background(Color(argb))) },
                            label = { Text(name) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Clarear ${lighten.toInt()}%", Modifier.width(110.dp))
                    Slider(value = lighten, onValueChange = { lighten = it }, valueRange = 0f..50f, steps = 49)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = picked.isNotEmpty(), onClick = {
                val hits = editor.generateMask(picked, MaskGenerator.MASK_COLORS[maskIndex].second, lighten.toInt() / 100f, scope)
                state.changed()
                onDone(if (hits == 0) "Nenhum pixel dessas cores" else "Máscara gerada: $hits px")
            }) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
