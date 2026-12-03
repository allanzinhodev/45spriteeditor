package com.fortyfivestudios.spriteeditor.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fortyfivestudios.spriteeditor.EditorState
import com.fortyfivestudios.spriteeditor.core.outfit.OutfitColors
import kotlinx.coroutines.delay
import kotlin.math.min

/**
 * The outfit as the game shows it: base plus the chosen addons, colorized by the masks, in the
 * current direction and mount, animated with the group's frame durations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OutfitPreview(state: EditorState) {
    state.tick
    val editor = state.editor
    val g = editor.group
    val c = editor.cell
    var playing by remember { mutableStateOf(true) }
    var frame by remember { mutableIntStateOf(0) }
    var addons by remember { mutableIntStateOf(0) }
    val colors = remember { mutableStateListOf(*OutfitColors.DEFAULT.toTypedArray()) }
    var choosing by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(playing, c.group, g.frames) {
        frame = 0
        while (playing && g.frames > 1) {
            delay(maxOf(40L, (g.animation?.durations?.getOrNull(frame)?.minimum ?: 100).toLong()))
            frame = (frame + 1) % g.frames
        }
    }
    val shown = if (playing) frame % g.frames else c.frame
    val img = OutfitColors.compose(g, c.x, c.z, shown, addons, colors.toIntArray())
    val bitmap = remember(img.width, img.height) { Bitmap.createBitmap(img.width, img.height, Bitmap.Config.ARGB_8888) }
    bitmap.setPixels(img.pixels, 0, img.width, 0, 0, img.width, img.height)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(150.dp).background(Color(0xFF3A3A3A), RoundedCornerShape(6.dp))) {
            Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                state.tick; shown
                val scale = min(size.width / img.width, size.height / img.height).toInt().coerceAtLeast(1)
                val w = img.width * scale; val h = img.height * scale
                drawImage(
                    bitmap.asImageBitmap(),
                    dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()),
                    dstSize = IntSize(w, h), filterQuality = FilterQuality.None,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { playing = !playing }) { Text(if (playing) "Pausar" else "Animar") }
            Text(if (playing) "frame ${shown + 1}/${g.frames}" else "frame do editor", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutfitColors.PART_LABELS.forEachIndexed { part, label ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { choosing = part }) {
                    Box(Modifier.size(36.dp).background(Color(OutfitColors.hsiToArgb(colors[part])), RoundedCornerShape(4.dp)).border(1.dp, Color.Gray, RoundedCornerShape(4.dp)))
                    Text(label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (g.patternY > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (y in 1 until g.patternY) {
                val bit = 1 shl (y - 1)
                FilterChip(selected = addons and bit != 0, onClick = { addons = addons xor bit }, label = { Text("Addon $y") })
            }
        }
    }

    choosing?.let { part ->
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text("Cor: ${OutfitColors.PART_LABELS[part]}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (row in 0 until OutfitColors.VALUES) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (col in 0 until OutfitColors.STEPS) {
                            val index = row * OutfitColors.STEPS + col
                            val on = colors[part] == index
                            Box(
                                Modifier.size(26.dp).background(Color(OutfitColors.hsiToArgb(index)))
                                    .border(if (on) 3.dp else 0.dp, if (on) Color.White else Color.Transparent)
                                    .clickable { colors[part] = index; choosing = null }
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = null }) { Text("Fechar") } },
        )
    }
}
