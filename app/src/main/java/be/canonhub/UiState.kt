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
