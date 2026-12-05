@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package be.canonhub

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.RemoteViews
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// =====================================================================
// Préréglages d'impression
// =====================================================================

data class PrintPreset(
    val name: String,
    val route: Route,
    val opts: String,
    val gp: Map<String, String>,
    val copies: Int,
    val duplex: Boolean,
    val eco: Boolean,
) {
    fun sig() = "$route|$opts|$gp|$copies|$duplex|$eco"

    fun describe(): String {
        val o = printOptsOf(opts)
        val paper = if (route == Route.Driver) gp["PageSize"] ?: o.paper.label else o.paper.label
        return listOfNotNull(
            paper, if (o.color) "Couleur" else "N&B", o.quality.label,
            if (copies > 1) "$copies ex." else null, if (duplex) "R/V" else null, if (eco) "Éco" else null,
        ).joinToString(" · ")
    }

    fun json(): JSONObject = JSONObject().put("n", name).put("r", route.name).put("o", opts)
        .put("g", JSONObject(gp as Map<*, *>)).put("c", copies).put("d", duplex).put("e", eco)

    companion object {
        fun of(j: JSONObject): PrintPreset? = runCatching {
            val g = j.optJSONObject("g")
            PrintPreset(
                j.getString("n"), Route.valueOf(j.getString("r")), j.getString("o"),
                g?.keys()?.asSequence()?.associateWith { g.getString(it) }.orEmpty(),
                j.optInt("c", 1), j.optBoolean("d"), j.optBoolean("e"),
            )
        }.getOrNull()
    }
}

object PrintPresets {
    private fun read(p: PrinterPrefs, k: String): List<PrintPreset> = runCatching {
        val a = JSONArray(p.str(k, "[]"))
        (0 until a.length()).mapNotNull { PrintPreset.of(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun write(p: PrinterPrefs, k: String, l: List<PrintPreset>) =
        p.setStr(k, JSONArray().also { a -> l.forEach { a.put(it.json()) } }.toString())

    fun saved(p: PrinterPrefs) = read(p, "presets")
    fun setSaved(p: PrinterPrefs, l: List<PrintPreset>) = write(p, "presets", l)
    fun recent(p: PrinterPrefs) = read(p, "presetsRecent")

    /** Mémorise un réglage utilisé (3 derniers, sans doublon, ni copie d'un préréglage enregistré). */
    fun pushRecent(p: PrinterPrefs, x: PrintPreset) {
        val savedSig = saved(p).map { it.sig() }.toSet()
        write(p, "presetsRecent", (listOf(x) + recent(p).filter { it.sig() != x.sig() }).filter { it.sig() !in savedSig }.take(3))
    }
}

/** Préréglage demandé de l'extérieur (raccourci) : appliqué à l'ouverture de l'écran Imprimer. */
object PendingPrint {
    var preset by mutableStateOf<PrintPreset?>(null)
    /** « Copier avec la Canon » : imprimer tout de suite en A4, 1 page par feuille. */
    var copy by mutableStateOf(false)
}

@Composable
fun PresetBar(
    saved: List<PrintPreset>,
    recent: List<PrintPreset>,
    current: () -> PrintPreset,
    onApply: (PrintPreset) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (PrintPreset) -> Unit,
) {
    var ask by remember { mutableStateOf<String?>(null) }
    var manage by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        saved.forEach { p ->
            AssistChip(
                onClick = { onApply(p) }, label = { Text(p.name, maxLines = 1) },
                leadingIcon = { Icon(Icons.Filled.Bookmark, null, Modifier.size(18.dp)) },
            )
        }
        recent.forEach { p ->
            AssistChip(
                onClick = { onApply(p) }, label = { Text(p.describe(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.History, null, Modifier.size(18.dp)) },
            )
        }
        AssistChip(
            onClick = { ask = current().describe() }, label = { Text("Enregistrer") },
            leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) },
        )
        if (saved.isNotEmpty()) AssistChip(onClick = { manage = true }, label = { Text("Gérer") })
    }
    if (manage) AlertDialog(
        onDismissRequest = { manage = false },
        title = { Text("Préréglages") },
        text = {
            Column {
                saved.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Hint(p.describe())
                        }
                        IconButton(onClick = { onDelete(p) }) { Icon(Icons.Filled.Close, "Supprimer ${p.name}") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { manage = false }) { Text("Fermer") } },
    )
    ask?.let { init ->
        var name by remember(init) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Nouveau préréglage") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Hint(init)
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Nom") }, placeholder = { Text("ex. Facture N&B") })
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()); ask = null }) { Text("Enregistrer") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Annuler") } },
        )
    }
}

// =====================================================================
// Estimation feuilles / durée
// =====================================================================

object Estimate {
    /** Nombre de pages d'une plage « 1-3, 5 » (vide = toutes). */
    fun pages(range: String, total: Int): Int {
        if (range.isBlank() || total <= 0) return total.coerceAtLeast(1)
        val s = HashSet<Int>()
        range.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            val a = part.substringBefore('-').trim().toIntOrNull()
            val b = if ('-' in part) part.substringAfter('-').trim().toIntOrNull() ?: total else a
            if (a != null && b != null) for (i in a.coerceAtLeast(1)..b.coerceAtMost(total)) s.add(i)
        }
        return s.size.coerceAtLeast(1)
    }

    fun sides(pages: Int, copies: Int, nUp: Int, mode: Imposition, poster: Int): Int = when (mode) {
        Imposition.Poster -> poster * poster
        Imposition.Booklet -> ((pages + 3) / 4) * 2
        else -> (pages + nUp - 1) / nUp.coerceAtLeast(1)
    } * copies.coerceAtLeast(1)

    fun sheets(pages: Int, copies: Int, nUp: Int, mode: Imposition, poster: Int, duplex: Boolean): Int {
        val sd = sides(pages, copies, nUp, mode, poster)
        return if (duplex || mode == Imposition.Booklet) (sd + 1) / 2 else sd
    }

    fun text(pages: Int, copies: Int, nUp: Int, mode: Imposition, poster: Int, duplex: Boolean, q: Quality, color: Boolean): String {
        val sides = sides(pages, copies, nUp, mode, poster)
        val sheets = sheets(pages, copies, nUp, mode, poster, duplex)
        val per = when (q) { Quality.Draft -> 6; Quality.Standard -> if (color) 14 else 8; Quality.High -> 45 }
        val sec = 15 + sides * per
        val t = if (sec < 60) "${((sec + 9) / 10) * 10} s" else "${(sec + 30) / 60} min"
        return "≈ $sheets feuille${if (sheets > 1) "s" else ""} · ~$t (estimation)"
    }
}
