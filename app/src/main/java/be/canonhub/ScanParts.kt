@file:OptIn(ExperimentalMaterial3Api::class)

package be.canonhub

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.print.PrintManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.print.PrintHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

@Composable
fun ScanOptions(
    area: Area, onArea: (Area) -> Unit, dpi: Int, onDpi: (Int) -> Unit, color: Boolean, onColor: (Boolean) -> Unit,
    cardLabel: String = "Carte",
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Area.entries.forEach { a ->
                FilterChip(selected = area == a, onClick = { onArea(a) }, label = { Text(if (a == Area.Card) cardLabel else a.label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(75, 150, 300, 600).forEach { d ->
                FilterChip(selected = dpi == d, onClick = { onDpi(d) }, label = { Text("$d dpi") })
            }
        }
        ColorChips(color, onColor)
        if (area != Area.A4) Text("Placez le document contre le coin repère de la vitre.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun FilterChips(value: Filter, onChange: (Filter) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Filter.entries.forEach { f ->
            FilterChip(selected = value == f, onClick = { onChange(f) }, label = { Text(f.label) })
        }
    }
}

/** Choix des corrections automatiques (scan et copie). */
@Composable
fun FixPicker(fix: Fix, onChange: (Fix) -> Unit) {
    OptChips("Correction auto", Enhance.Mode.entries, fix.mode, { it.label }) { m ->
        val old = m == Enhance.Mode.Faded || m == Enhance.Mode.OldBw
        onChange(fix.copy(mode = m, dust = fix.dust || old))
    }
    if (fix.mode.hint.isNotEmpty()) Hint(fix.mode.hint)
    Toggle("Dépoussiérer (taches, poussières)", fix.dust) { onChange(fix.copy(dust = it)) }
    Toggle("Accentuer la netteté", fix.sharp) { onChange(fix.copy(sharp = it)) }
}

/** Enregistrement en attente de validation du classement. */
class SavePlan(val guess: Classify.Guess)

/** Rectos (1re moitié) et versos (2e moitié) remis dans l'ordre r1, v1, r2, v2… */
fun interleave(l: List<Page>, reverse: Boolean): List<Page> {
    val h = l.size / 2
    val r = l.take(h)
    val v = l.drop(h).let { if (reverse) it.reversed() else it }
    return r.indices.flatMap { listOf(r[it], v[it]) } + l.drop(2 * h)
}

/** Vignettes des pages numérisées ; la page choisie est encadrée. */
@Composable
fun PageStrip(pages: List<Page>, sel: Int, onMove: ((Int, Int) -> Unit)? = null, onSelect: (Int) -> Unit) {
    // Appui long puis glisser : réordonne les pages.
    var drag by remember { mutableIntStateOf(-1) }
    var dx by remember { mutableFloatStateOf(0f) }
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(pages.size) { i ->
            val p = pages[i]
            val th by androidx.compose.runtime.produceState<Bitmap?>(null, p) {
                value = withContext(Dispatchers.Default) { Images.decode(p.bytes, 240)?.let { Images.rotate(it, p.rot) } }
            }
            val on = i == sel
            val moving = drag == i
            Column(
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                modifier = Modifier
                    .zIndex(if (moving) 1f else 0f)
                    .graphicsLayer {
                        if (moving) { translationX = dx; scaleX = 1.08f; scaleY = 1.08f; shadowElevation = 12f }
                    }
                    .then(
                        if (onMove == null) Modifier else Modifier.pointerInput(i, pages.size) {
                            val step = (64 + 8).dp.toPx()
                            detectDragGesturesAfterLongPress(
                                onDragStart = { drag = i; dx = 0f },
                                onDrag = { c, d -> c.consume(); dx += d.x },
                                onDragEnd = {
                                    val to = (i + kotlin.math.round(dx / step).toInt()).coerceIn(0, pages.size - 1)
                                    drag = -1; dx = 0f
                                    if (to != i) onMove(i, to)
                                },
                                onDragCancel = { drag = -1; dx = 0f },
                            )
                        },
                    )
                    .semantics {
                        if (onMove != null) customActions = listOfNotNull(
                            if (i > 0) CustomAccessibilityAction("Déplacer à gauche") { onMove(i, i - 1); true } else null,
                            if (i < pages.size - 1) CustomAccessibilityAction("Déplacer à droite") { onMove(i, i + 1); true } else null,
                        )
                    },
            ) {
                Card(
                    onClick = { onSelect(i) },
                    shape = MaterialTheme.shapes.small,
                    border = androidx.compose.foundation.BorderStroke(
                        if (on) 2.dp else 1.dp,
                        if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.size(64.dp, 88.dp).semantics { contentDescription = "Page ${i + 1}" + if (on) ", sélectionnée" else "" },
                ) {
                    th?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                        ?: Skeleton(Modifier.fillMaxSize())
                }
                Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (onMove != null && pages.size > 1) Hint("Appui long puis glisser pour réordonner.")
}
