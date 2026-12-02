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
// État conservé entre les onglets (l'écran quitté garde fichier, options, scans, tâches en cours)
// =====================================================================

class ScreenStore {
    val map = HashMap<String, Any>()
    /** Incrémenté quand un écran déclare son état « busy » : l'appli s'y abonne. */
    var version by mutableIntStateOf(0)
    private val scopes = HashMap<String, CoroutineScope>()

    /** Portée de tâches d'un écran : survit au changement d'onglet (scan, impression continuent). */
    fun scope(key: String): CoroutineScope = scopes.getOrPut(key) { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    fun dispose() { scopes.values.forEach { it.cancel() }; scopes.clear() }

    @Suppress("UNCHECKED_CAST")
    fun <T> state(key: String): MutableState<T>? = map[key] as? MutableState<T>
}

val LocalStore = staticCompositionLocalOf { ScreenStore() }

/** Comme remember, mais conservé tant que l'appli vit (clé unique « Écran.variable »). */
@Composable
fun <T : Any> keep(key: String, init: () -> T): T {
    val s = LocalStore.current
    val fresh = remember { !s.map.containsKey(key) }
    @Suppress("UNCHECKED_CAST")
    val v = remember { s.map.getOrPut(key) { init() } as T }
    if (fresh && key.endsWith(".busy")) LaunchedEffect(Unit) { s.version++ }
    return v
}

@Composable
fun keepScope(key: String): CoroutineScope = LocalStore.current.scope(key)

/** Dernier résultat d'un écran qui efface son message (Numériser). */
object Results {
    private val m = HashMap<String, String>()
    fun put(k: String, v: String) { m[k] = v }
    fun take(k: String): String? = m.remove(k)
}

// =====================================================================
// Préférences d'affichage
// =====================================================================

object UiPrefs {
    var dynamic by mutableStateOf(false)
    var haptic by mutableStateOf(true)
    var doneNotif by mutableStateOf(true)
    /** false = mode simple : options avancées masquées. */
    var expert by mutableStateOf(true)
    /** 0 = système, 1 = clair, 2 = sombre. */
    var theme by mutableIntStateOf(0)

    fun load(p: PrinterPrefs) {
        expert = p.bool("uiExpert", true)
        theme = p.int("uiTheme", 0)
        dynamic = p.bool("uiDynamic", false)
        haptic = p.bool("uiHaptic", true)
        doneNotif = p.bool("uiDoneNotif", true)
    }
}

/** Retour haptique : tap, succès, erreur. */
object Buzz {
    fun tap(v: View) { if (UiPrefs.haptic) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
    fun ok(v: View) {
        if (UiPrefs.haptic) v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    }
    fun err(v: View) {
        if (UiPrefs.haptic) v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
    }
}

@Composable
fun ErgoSettings(prefs: PrinterPrefs) {
    Section("Affichage et confort", Icons.Filled.Palette, sub = "Couleurs, vibrations, fin de traitement") {
        if (Build.VERSION.SDK_INT >= 31) {
            Toggle("Couleurs du fond d'écran (Material You)", UiPrefs.dynamic) { UiPrefs.dynamic = it; prefs.setBool("uiDynamic", it) }
        }
        Label("Thème")
        Segmented(listOf(0, 1, 2), UiPrefs.theme, { when (it) { 1 -> "Clair"; 2 -> "Sombre"; else -> "Système" } }) {
            UiPrefs.theme = it; prefs.setInt("uiTheme", it)
        }
        Toggle("Mode expert (toutes les options)", UiPrefs.expert) { UiPrefs.expert = it; prefs.setBool("uiExpert", it) }
        Toggle("Vibrations", UiPrefs.haptic) { UiPrefs.haptic = it; prefs.setBool("uiHaptic", it) }
        Toggle("Avertir à la fin d'un traitement", UiPrefs.doneNotif) { UiPrefs.doneNotif = it; prefs.setBool("uiDoneNotif", it) }
        Hint("Appli en arrière-plan : notification. Autre écran : bandeau en bas.")
    }
}

// =====================================================================
// Annulation par bandeau (au lieu des confirmations)
// =====================================================================

val LocalAppScope = staticCompositionLocalOf<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.Main) }

/** Bandeau « Annuler » : [onUndo] si touché, sinon [onCommit] (aussi si l'appli se ferme). */
fun undoable(scope: CoroutineScope, snack: SnackbarHostState, text: String, onUndo: () -> Unit, onCommit: () -> Unit = {}) {
    scope.launch {
        snack.currentSnackbarData?.dismiss()
        val r = try {
            snack.showSnackbar(text, "Annuler", duration = SnackbarDuration.Short)
        } catch (e: CancellationException) { onCommit(); throw e }
        if (r == SnackbarResult.ActionPerformed) onUndo() else onCommit()
    }
}

// =====================================================================
// Progression par étapes
// =====================================================================

object Steps {
    val names = listOf("Préparation", "Numérisation", "Analyse", "Mise en page", "Impression", "Enregistrement")

    fun of(msg: String): Int? {
        val s = msg.lowercase()
        return when {
            "séchage" in s || "envoi" in s || "préparation page" in s ||
                ("impression" in s && "préparation de l'impression" !in s) -> 4
            "numéris" in s -> 1
            "analyse" in s || "recherche" in s || "séparation" in s || "lecture" in s || "détection" in s -> 2
            "mise en page" in s || "planche" in s || "création" in s || "feuille " in s || s.startsWith("page ") || s.startsWith("image ") -> 3
            "enregistrement" in s || "export" in s -> 5
            "préparation" in s -> 0
            else -> null
        }
    }

    /** « page 2/5 » → 0,4 ; sinon null (progression indéterminée). */
    fun frac(msg: String): Float? = Regex("(\\d+)\\s*/\\s*(\\d+)").find(msg)?.let {
        val a = it.groupValues[1].toFloat(); val b = it.groupValues[2].toFloat()
        if (b > 1f && a <= b) a / b else null
    }
}

/** Étapes franchies (✓) et étape en cours (●). À afficher seulement pendant un traitement. */
@Composable
fun StepChips(msg: String) {
    val seen = remember { mutableStateListOf<Int>() }
    val cur = Steps.of(msg)
    LaunchedEffect(cur) { if (cur != null && cur !in seen) seen.add(cur) }
    if (seen.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        seen.forEachIndexed { i, s ->
            if (i > 0) Text("  ›  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            val on = s == cur
            Text(
                (if (on) "● " else "✓ ") + Steps.names[s],
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun StepBar(msg: String) {
    val f = Steps.frac(msg)
    if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().clip(CircleShape))
    else LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape))
    StepChips(msg)
}

// =====================================================================
// Aperçu plein écran avec zoom
// =====================================================================

fun docPages(ctx: Context, uri: Uri): Int = runCatching {
    if ((ctx.contentResolver.getType(uri) ?: "") != "application/pdf") 1
    else ctx.contentResolver.openFileDescriptor(uri, "r")!!.use { fd -> android.graphics.pdf.PdfRenderer(fd).use { it.pageCount } }
}.getOrDefault(1)

fun renderPage(ctx: Context, uri: Uri, page: Int, max: Int): Bitmap? = runCatching {
    if ((ctx.contentResolver.getType(uri) ?: "") == "application/pdf") {
        ctx.contentResolver.openFileDescriptor(uri, "r")!!.use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { r ->
                r.openPage(page.coerceIn(0, r.pageCount - 1)).use { p ->
                    val k = max.toFloat() / maxOf(p.width, p.height)
                    val b = Bitmap.createBitmap((p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    b.eraseColor(android.graphics.Color.WHITE)
                    p.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    b
                }
            }
        }
    } else Images.decode(ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }, max)
}.getOrNull()

@Composable
fun ZoomPreview(uri: Uri, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var page by remember { mutableIntStateOf(0) }
    val count by produceState(1, uri) { value = withContext(Dispatchers.IO) { docPages(ctx, uri) } }
    val bmp by produceState<Bitmap?>(null, uri, page) {
        value = null
        value = withContext(Dispatchers.IO) { renderPage(ctx, uri, page, 2000) }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(page) { scale = 1f; off = Offset.Zero }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        AnimatedVisibility(
            shown,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(260), initialScale = 0.6f),
        ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val b = bmp
            if (b == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            else Image(
                b.asImageBitmap(), "Page ${page + 1}",
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            off = if (scale <= 1f) Offset.Zero else off + pan
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1f) { scale = 1f; off = Offset.Zero } else scale = 2.5f
                        })
                    }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = off.x; translationY = off.y },
                contentScale = ContentScale.Fit,
            )
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = 8.dp)) {
                Icon(Icons.Filled.Close, "Fermer", tint = Color.White)
            }
            if (count > 1) Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(enabled = page > 0, onClick = { page-- }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Page précédente", tint = Color.White) }
                Text("${page + 1} / $count", color = Color.White)
                IconButton(enabled = page < count - 1, onClick = { page++ }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Page suivante", tint = Color.White) }
            }
            Text(
                "Pincer pour zoomer · double tap", Modifier.align(Alignment.TopStart).padding(top = 44.dp, start = 16.dp),
                color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall,
            )
        }
        }
    }
}

// =====================================================================
// Sections repliables pilotées (résumé en puces → ouvre et fait défiler)
// =====================================================================

class Jumps {
    val reqs = HashMap<String, BringIntoViewRequester>()
    fun req(k: String) = reqs.getOrPut(k) { BringIntoViewRequester() }
}

@Composable
fun CFold(
    key: String,
    title: String,
    icon: ImageVector,
    open: Set<String>,
    jumps: Jumps,
    sub: String? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    help: String? = null,
    onToggle: (String) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val on = key in open
    val rot by animateFloatAsState(if (on) 180f else 0f, label = "cfold")
    Card(
        Modifier.fillMaxWidth().bringIntoViewRequester(jumps.req(key)), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().clickable { onToggle(key) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(accent.copy(alpha = 0.14f), MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (sub != null) Hint(sub)
            }
            if (help != null) HelpButton(help)
            Icon(Icons.Filled.ExpandMore, if (on) "Replier" else "Déplier", Modifier.rotate(rot))
        }
        AnimatedVisibility(on) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
            }
        }
    }
}

/** Résumé des réglages en puces ; chaque puce ouvre sa section. */
@Composable
fun SummaryChips(items: List<Pair<String, String>>, onJump: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (label, key) ->
            AssistChip(onClick = { onJump(key) }, label = { Text(label, maxLines = 1) })
        }
    }
}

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

// =====================================================================
// Dernier fichier imprimé (widget, raccourci « Réimprimer »)
// =====================================================================

object LastFile {
    fun file(ctx: Context): File? = Journal.latest(ctx)?.let { Journal.fileOf(ctx, it) }
    fun uri(ctx: Context): Uri? = Journal.latest(ctx)?.let { Journal.uri(ctx, it) }
    fun name(ctx: Context): String = Journal.latest(ctx)?.name.orEmpty()
    fun mime(ctx: Context): String = Journal.latest(ctx)?.mime ?: "application/pdf"
}

// =====================================================================
// Raccourcis dynamiques
// =====================================================================

object Shortcuts {
    private const val USE = "sc_use_"

    /** Compte l'ouverture d'un écran (classement des raccourcis). */
    fun used(ctx: Context, s: Screen) = runCatching {
        if (s !in screens.map { it.first }) return@runCatching
        val p = PrinterPrefs(ctx)
        p.setInt(USE + s.name, p.int(USE + s.name, 0) + 1)
    }

    private val screens = listOf(
        Triple(Screen.Scan, "Numériser", R.drawable.ic_sc_scan),
        Triple(Screen.Copy, "Copier", R.drawable.ic_sc_copy),
        Triple(Screen.Print, "Imprimer", R.drawable.ic_sc_print),
    )

    /**
     * Tous dynamiques (plus de raccourcis statiques) : les lanceurs n'en montrent que 4.
     * Ordre : Scan 1 clic, Réimprimer, préréglages, puis écrans les plus ouverts.
     */
    fun update(ctx: Context) {
        runCatching {
            val p = PrinterPrefs(ctx)
            val l = mutableListOf<ShortcutInfoCompat.Builder>()
            l += ShortcutInfoCompat.Builder(ctx, "d_quickscan")
                .setShortLabel("Scan 1 clic")
                .setIcon(IconCompat.createWithResource(ctx, R.drawable.ic_sc_scan))
                .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("quick", true))
            if (LastFile.file(ctx) != null) {
                l += ShortcutInfoCompat.Builder(ctx, "reprint")
                    .setShortLabel("Réimprimer")
                    .setLongLabel("Réimprimer ${LastFile.name(ctx)}".take(25))
                    .setIcon(IconCompat.createWithResource(ctx, R.drawable.ic_sc_print))
                    .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("reprint", true))
            }
            (PrintPresets.saved(p) + PrintPresets.recent(p)).take(2).forEachIndexed { i, x ->
                l += ShortcutInfoCompat.Builder(ctx, "preset$i")
                    .setShortLabel(x.name.take(10))
                    .setLongLabel(x.name.take(25))
                    .setIcon(IconCompat.createWithResource(ctx, R.drawable.ic_sc_print))
                    .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("preset", x.json().toString()))
            }
            // Écrans : les plus ouverts d'abord (à égalité : Numériser, Copier, Imprimer).
            screens.sortedByDescending { p.int(USE + it.first.name, 0) }.forEach { (s, label, icon) ->
                l += ShortcutInfoCompat.Builder(ctx, "d_" + s.name)
                    .setShortLabel(label)
                    .setIcon(IconCompat.createWithResource(ctx, icon))
                    .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("screen", s.name))
            }
            val max = minOf(4, ShortcutManagerCompat.getMaxShortcutCountPerActivity(ctx)).coerceAtLeast(1)
            ShortcutManagerCompat.setDynamicShortcuts(ctx, l.take(max).mapIndexed { i, b -> b.setRank(i).build() })
        }
    }
}

// =====================================================================
// État de l'imprimante partagé (accueil, bandeau)
// =====================================================================

class PrinterLive {
    var status by mutableStateOf<HomeStatus?>(null)
    var tick by mutableIntStateOf(0)
    fun refresh() { tick++ }
}

val LocalPrinter = staticCompositionLocalOf { PrinterLive() }

/** Bandeau fin : imprimante, rappel des buses, traitement en cours ailleurs. */
@Composable
fun StatusStrip(
    modifier: Modifier,
    ip: String,
    clogDays: Long?,
    jobs: List<Pair<Screen, String>>,
    onMaint: () -> Unit,
    onJob: (Screen) -> Unit,
) {
    val live = LocalPrinter.current
    val st = live.status
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(
            Modifier.fillMaxWidth().clickable { live.refresh() }.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val dot = when { ip.isBlank() -> Color(0xFFB0BEC5); st == null -> Color(0xFFB0BEC5); st.online -> Color(0xFF22C55E); else -> Color(0xFFEF4444) }
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(
                when { ip.isBlank() -> "Aucune imprimante"; st == null -> "Vérification…"; st.online -> "Imprimante prête"; else -> "Imprimante injoignable" },
                Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (clogDays != null) Row(
                Modifier.clip(CircleShape).background(Color(0x33FFB300)).clickable(onClick = onMaint).padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Warning, null, Modifier.size(14.dp), tint = Color(0xFFB7791F))
                Spacer(Modifier.width(4.dp))
                Text("Buses · $clogDays j", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB7791F))
            }
        }
        val waiting = Later.count
        if (waiting > 0) Row(
            Modifier.fillMaxWidth().clickable { Nav.go(Screen.Diag) }.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$waiting impression(s) en attente : envoi dès que l'imprimante répond", Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        jobs.forEach { (sc, m) ->
            Row(
                Modifier.fillMaxWidth().clickable { onJob(sc) }.background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${sc.title} : ${m.ifBlank { "en cours…" }}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text("Voir", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

// =====================================================================
// Widget 2×2 : état + Copier, Scan 1 clic, Réimprimer, Imprimer
// =====================================================================

class ActionsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { update(ctx) }

    companion object {
        private fun open(ctx: Context, code: Int, fill: Intent.() -> Unit) = android.app.PendingIntent.getActivity(
            ctx, 300 + code,
            Intent(ctx, MainActivity::class.java).apply(fill).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun update(ctx: Context, st: HomeStatus? = null) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, ActionsWidget::class.java))
                if (ids.isEmpty()) return
                val p = PrinterPrefs(ctx)
                if (st != null) {
                    val t = java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE).format(java.util.Date())
                    p.setStr("wStatus", (if (st.online) "● Prête" else "○ Injoignable") + " · $t")
                }
                val last = LastFile.name(ctx)
                val v = RemoteViews(ctx.packageName, R.layout.widget_actions).apply {
                    setTextViewText(R.id.wa_status, p.str("wStatus", "Canon G3000"))
                    setTextViewText(R.id.wa_reprint, if (last.isBlank() || LastFile.file(ctx) == null) "Réimprimer" else "↻ ${last.take(14)}")
                    setOnClickPendingIntent(R.id.wa_status, open(ctx, 0) {})
                    setOnClickPendingIntent(R.id.wa_copy, open(ctx, 1) { putExtra("screen", Screen.Copy.name) })
                    setOnClickPendingIntent(R.id.wa_quick, open(ctx, 2) { putExtra("quick", true) })
                    setOnClickPendingIntent(R.id.wa_reprint, open(ctx, 3) { putExtra("reprint", true) })
                    setOnClickPendingIntent(R.id.wa_print, open(ctx, 4) { putExtra("screen", Screen.Print.name) })
                }
                mgr.updateAppWidget(ids, v)
            }
        }
    }
}
