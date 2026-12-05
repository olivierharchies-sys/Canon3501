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
