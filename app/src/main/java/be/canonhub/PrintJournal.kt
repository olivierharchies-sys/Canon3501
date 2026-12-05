@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package be.canonhub

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import androidx.compose.material.icons.automirrored.filled.ReceiptLong

// =====================================================================
// Journal d'impression (et dernier fichier)
// =====================================================================

data class JEntry(val id: Long, val name: String, val mime: String, val file: String, val summary: String, val result: String) {
    val ok get() = result.isNotBlank() && !isFailure(result)
    fun json(): JSONObject = JSONObject().put("i", id).put("n", name).put("m", mime).put("f", file).put("s", summary).put("r", result)

    companion object {
        fun of(j: JSONObject) = JEntry(j.getLong("i"), j.optString("n"), j.optString("m"), j.optString("f"), j.optString("s"), j.optString("r"))
    }
}

object Journal {
    private const val MAX = 20
    private const val FILES = 8
    private fun dir(ctx: Context) = File(ctx.filesDir, "journal").apply { mkdirs() }
    private fun sp(ctx: Context) = ctx.getSharedPreferences("journal", Context.MODE_PRIVATE)

    @Synchronized
    fun list(ctx: Context): List<JEntry> = runCatching {
        val a = JSONArray(sp(ctx).getString("l", "[]"))
        (0 until a.length()).map { JEntry.of(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    @Synchronized
    private fun save(ctx: Context, l: List<JEntry>) {
        sp(ctx).edit().putString("l", JSONArray().also { a -> l.forEach { a.put(it.json()) } }.toString()).apply()
        // Fichiers : seulement pour les plus récents ; les autres sont effacés.
        val keep = l.take(FILES).map { it.file }.toSet()
        dir(ctx).listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
    }

    fun fileOf(ctx: Context, e: JEntry): File? = File(dir(ctx), e.file).takeIf { e.file.isNotBlank() && it.exists() }

    fun uri(ctx: Context, e: JEntry): Uri? = fileOf(ctx, e)?.let { FileProvider.getUriForFile(ctx, "be.canonhub.files", it) }

    fun latest(ctx: Context): JEntry? = list(ctx).firstOrNull { fileOf(ctx, it) != null }

    /** Ajoute une impression (copie du document ≤ 50 Mo) ; renvoie son identifiant. */
    fun add(ctx: Context, src: Uri, mime: String, name: String, summary: String): Long {
        val id = System.currentTimeMillis()
        val l = list(ctx)
        // Réimpression d'un document du journal : même fichier, pas de nouvelle copie.
        val reused = l.firstOrNull { uri(ctx, it) == src }
        val fname = reused?.file ?: run {
            val ext = if (mime == "application/pdf") "pdf" else if (mime == "image/png") "png" else "jpg"
            val f = File(dir(ctx), "$id.$ext")
            runCatching {
                var n = 0L
                ctx.contentResolver.openInputStream(src)!!.use { i ->
                    f.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val r = i.read(buf); if (r < 0) break
                            n += r; if (n > 50L * 1024 * 1024) throw IOException("trop gros")
                            o.write(buf, 0, r)
                        }
                    }
                }
                f.name
            }.getOrElse { f.delete(); "" }
        }
        save(ctx, (listOf(JEntry(id, name, mime, fname, summary, "")) + l).take(MAX))
        Shortcuts.update(ctx)
        ActionsWidget.update(ctx)
        return id
    }

    fun finish(ctx: Context, id: Long, result: String) {
        save(ctx, list(ctx).map { if (it.id == id) it.copy(result = result.take(200)) else it })
    }

    fun remove(ctx: Context, id: Long) {
        save(ctx, list(ctx).filter { it.id != id })
        Shortcuts.update(ctx); ActionsWidget.update(ctx)
    }
}

@Composable
fun JournalScreen(m: Modifier) {
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val appScope = LocalAppScope.current
    var list by remember { mutableStateOf<List<JEntry>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { list = withContext(Dispatchers.IO) { Journal.list(ctx) } }
    val l = list
    if (l != null && l.isEmpty()) {
        EmptyState(m, Icons.AutoMirrored.Filled.ReceiptLong, "Aucune impression", "Les impressions apparaîtront ici, prêtes à être relancées.")
        return
    }
    LazyColumn(
        m.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (l == null) item { SkeletonRows() }
        items(l ?: emptyList(), key = { it.id }) { e ->
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (e.result.isBlank()) Icons.Filled.HourglassEmpty else if (e.ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
                        if (e.result.isBlank()) "En cours ou inconnu" else if (e.ok) "Réussie" else "Échec",
                        tint = if (e.result.isBlank()) MaterialTheme.colorScheme.outline else if (e.ok) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                    )
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(e.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            DateUtils.getRelativeTimeSpanString(e.id).toString() + (if (e.summary.isNotBlank()) " · ${e.summary}" else ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        if (e.result.isNotBlank() && !e.ok) Text(
                            e.result, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (Journal.fileOf(ctx, e) != null) IconButton(onClick = {
                        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("reprintId", e.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
                    }) { Icon(Icons.Filled.Refresh, "Réimprimer ${e.name}") }
                    IconButton(onClick = {
                        list = list?.filter { it.id != e.id }
                        undoable(appScope, snack, "Entrée supprimée", onUndo = { reload++ }) { Journal.remove(ctx, e.id) }
                    }) { Icon(Icons.Filled.Delete, "Supprimer ${e.name}") }
                }
            }
        }
    }
}
