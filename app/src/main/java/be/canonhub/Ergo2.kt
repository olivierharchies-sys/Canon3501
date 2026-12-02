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
// Navigation demandée depuis un écran (diagnostic, journal, recherche…)
// =====================================================================

object Nav {
    var request by mutableStateOf<Screen?>(null)
    fun go(s: Screen) { request = s }
}

// =====================================================================
// Aide contextuelle « ? »
// =====================================================================

object Help {
    val topics: Map<String, Triple<String, ImageVector, String>> = mapOf(
        "route" to Triple(
            "Envoyer avec", Icons.Filled.Print,
            "• Pilote intégré : sans service Canon, tous les réglages (papier, qualité, pages).\n" +
                "• Service Android : fenêtre d'impression du téléphone.\n" +
                "• Canon PRINT : ouvre l'appli officielle.\n" +
                "• Direct (IPP) : envoi sans fenêtre, si l'imprimante l'accepte.",
        ),
        "paper" to Triple(
            "Papier", Icons.Filled.Description,
            "Choisissez le type posé dans le bac : il règle la quantité d'encre.\n" +
                "Papier photo sur réglage « ordinaire » : couleurs ternes, séchage long.",
        ),
        "layout" to Triple(
            "Mise en page", Icons.Filled.ViewModule,
            "• Pages par feuille : économise le papier.\n• Livret : feuilles pliées en deux.\n" +
                "• Affiche : agrandit sur plusieurs feuilles à coller.\n• Sans bordure : photo jusqu'au bord.",
        ),
        "quality" to Triple(
            "Qualité", Icons.Filled.Palette,
            "Brouillon : rapide, ~40 % d'encre en moins.\nStandard : documents courants.\n" +
                "Élevée : photos, plus lent. Économie d'encre : noir en gris foncé.",
        ),
        "duplex" to Triple(
            "Recto-verso manuel", Icons.Filled.Refresh,
            "1. Les pages impaires s'impriment.\n2. Retournez la pile, remettez-la dans le bac.\n" +
                "3. Touchez « Imprimer le verso ».\nPremier essai : 2 feuilles pour trouver le bon sens.",
        ),
        "scan" to Triple(
            "Numérisation", Icons.Filled.Search,
            "Document face contre la vitre, coin repère en haut à gauche.\n" +
                "75 dpi : aperçu. 300 dpi : documents. 600 dpi : photos, OCR fin.\n" +
                "Plusieurs documents : espacez-les d'au moins 5 mm.",
        ),
        "copy" to Triple(
            "Copie", Icons.Filled.Print,
            "Choisissez ce que vous copiez : format, recadrage et papier s'adaptent.\n" +
                "Carte ID : recto puis verso sur une même feuille.",
        ),
    )
}

@Composable
fun HelpButton(key: String) {
    val t = Help.topics[key] ?: return
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, "Aide : ${t.first}") }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        icon = { Icon(t.second, null) },
        title = { Text(t.first) },
        text = { Text(t.third) },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Compris") } },
    )
}

// =====================================================================
// Squelettes de chargement
// =====================================================================

@Composable
fun Skeleton(modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "sk")
    val a by tr.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "skA")
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = a)))
}

@Composable
fun SkeletonRows(n: Int = 5) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(n) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Skeleton(Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Skeleton(Modifier.fillMaxWidth(0.7f).height(14.dp))
                    Skeleton(Modifier.fillMaxWidth(0.4f).height(10.dp))
                }
            }
        }
    }
}

// =====================================================================
// Erreurs utiles
// =====================================================================

fun isFailure(msg: String) = msg.contains("chec", true) || msg.contains("refusée", true) || msg.contains("injoignable", true)

@Composable
fun ErrorActions(msg: String, busy: Boolean, onRetry: (() -> Unit)?, onOther: (() -> Unit)? = null, onLater: (() -> Unit)? = null) {
    if (busy || !isFailure(msg)) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onRetry != null) AssistChip(onClick = onRetry, label = { Text("Réessayer") }, leadingIcon = { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)) })
        AssistChip(onClick = { Nav.go(Screen.Diag) }, label = { Text("Diagnostic") }, leadingIcon = { Icon(Icons.Filled.MedicalServices, null, Modifier.size(18.dp)) })
        if (onOther != null) AssistChip(onClick = onOther, label = { Text("Autre voie") }, leadingIcon = { Icon(Icons.Filled.Print, null, Modifier.size(18.dp)) })
        if (onLater != null) AssistChip(onClick = onLater, label = { Text("Imprimer plus tard") }, leadingIcon = { Icon(Icons.Filled.Schedule, null, Modifier.size(18.dp)) })
    }
}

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

// =====================================================================
// Imprimer plus tard (imprimante hors ligne)
// =====================================================================

data class LaterJob(val id: Long, val file: String, val mime: String, val name: String, val preset: PrintPreset, val range: String) {
    fun json(): JSONObject = JSONObject().put("i", id).put("f", file).put("m", mime).put("n", name).put("p", preset.json()).put("r", range)

    companion object {
        fun of(j: JSONObject): LaterJob? = PrintPreset.of(j.getJSONObject("p"))?.let {
            LaterJob(j.getLong("i"), j.getString("f"), j.getString("m"), j.optString("n"), it, j.optString("r"))
        }
    }
}

object Later {
    private fun dir(ctx: Context) = File(ctx.filesDir, "later").apply { mkdirs() }
    private fun sp(ctx: Context) = ctx.getSharedPreferences("later", Context.MODE_PRIVATE)
    var count by mutableIntStateOf(-1)
        private set

    @Synchronized
    fun list(ctx: Context): List<LaterJob> = runCatching {
        val a = JSONArray(sp(ctx).getString("l", "[]"))
        (0 until a.length()).mapNotNull { LaterJob.of(a.getJSONObject(it)) }
    }.getOrDefault(emptyList()).also { count = it.size }

    @Synchronized
    private fun save(ctx: Context, l: List<LaterJob>) {
        sp(ctx).edit().putString("l", JSONArray().also { a -> l.forEach { a.put(it.json()) } }.toString()).apply()
        count = l.size
    }

    /** Voies sans fenêtre : seules possibles sans l'utilisateur. */
    fun supports(r: Route) = r == Route.Driver || r == Route.Ipp

    fun add(ctx: Context, src: Uri, mime: String, name: String, preset: PrintPreset, range: String) {
        val id = System.currentTimeMillis()
        val f = File(dir(ctx), "$id.${if (mime == "application/pdf") "pdf" else "img"}")
        ctx.contentResolver.openInputStream(src)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        save(ctx, list(ctx) + LaterJob(id, f.name, mime, name, preset, range))
        kick(ctx)
    }

    fun remove(ctx: Context, id: Long) {
        list(ctx).firstOrNull { it.id == id }?.let { File(dir(ctx), it.file).delete() }
        save(ctx, list(ctx).filter { it.id != id })
    }

    fun clear(ctx: Context) { list(ctx).forEach { remove(ctx, it.id) } }

    fun file(ctx: Context, j: LaterJob) = File(dir(ctx), j.file)

    /** Lance (ou relance) la tentative : réseau requis, nouvel essai toutes les 5 min. */
    fun kick(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<LaterWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 5, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("later", ExistingWorkPolicy.REPLACE, req)
    }
}

/** Impression sans écran (pilote intégré ou IPP) d'une tâche en attente. */
suspend fun laterPrint(ctx: Context, ip: String, j: LaterJob): String {
    val p = j.preset
    val o = printOptsOf(p.opts)
    val f = Later.file(ctx, j)
    val uri = Uri.fromFile(f)
    return when (p.route) {
        Route.Ipp -> directPrint(ctx, ip, uri, j.mime, p.copies, o.color)
        else -> {
            if (!Gutenprint.available) throw IOException("pilote intégré absent")
            val prep = o.quality == Quality.Draft || o.nUp > 1 || !o.color
            val (u, mm, rest) = if (prep) {
                val pf = withContext(Dispatchers.IO) { PrintPrep.prepare(ctx, uri, j.mime, o, j.range) }.first
                Triple(Uri.fromFile(pf), "application/pdf", "")
            } else Triple(uri, j.mime, j.range)
            val want = if (o.color) "Color" else "BW"
            val modes = runCatching { Gutenprint.choices(ctx, "PrintingMode", p.gp) }.getOrDefault(emptyList())
            val sel = if (modes.any { it.name == want }) p.gp + ("PrintingMode" to want) else p.gp
            val dpi = when (o.quality) { Quality.Draft -> 150; Quality.Standard -> 200; Quality.High -> 300 }
            val r = Gutenprint.print(ctx, ip, u, mm, sel, o.borderless, o.fill, dpi, job = Gutenprint.Job(p.copies, true, rest, o.orient, false), colorFix = true) { }
            markPrint(ctx)
            r
        }
    }
}

class LaterWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val p = PrinterPrefs(ctx)
        val jobs = Later.list(ctx)
        if (jobs.isEmpty() || p.ip.isBlank()) return Result.success()
        p.loadHints()
        val online = runCatching { homeStatus(p.ip).online }.getOrDefault(false)
        if (!online) return if (runAttemptCount < 96) Result.retry() else Result.success()
        var ok = 0
        val fails = mutableListOf<String>()
        for (j in jobs) {
            try {
                val r = laterPrint(ctx, p.ip, j)
                runCatching { Journal.finish(ctx, Journal.add(ctx, Uri.fromFile(Later.file(ctx, j)), j.mime, j.name, j.preset.describe()), r) }
                Later.remove(ctx, j.id); ok++
            } catch (e: Exception) { fails += "${j.name} : ${e.message}" }
        }
        Notif.show(
            ctx, Notif.JOB, "Impressions en attente",
            (if (ok > 0) "$ok document(s) imprimé(s). " else "") + fails.joinToString("\n"), screen = Screen.Journal,
        )
        return if (fails.isEmpty()) Result.success() else Result.retry()
    }
}

// =====================================================================
// Notification de fin avec actions
// =====================================================================

object DoneNotif {
    private fun act(ctx: Context, code: Int, fill: Intent.() -> Unit): PendingIntent = PendingIntent.getActivity(
        ctx, 500 + code,
        Intent(ctx, MainActivity::class.java).apply(fill).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    @android.annotation.SuppressLint("MissingPermission")
    fun show(ctx: Context, sc: Screen, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
            nm.createNotificationChannel(android.app.NotificationChannel("done", "Fin de traitement", android.app.NotificationManager.IMPORTANCE_DEFAULT))
            val b = NotificationCompat.Builder(ctx, "done")
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentTitle(sc.title + if (isFailure(text)) " : échec" else " : terminé")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(act(ctx, 0) { putExtra("screen", sc.name) })
            when (sc) {
                Screen.Print -> {
                    if (isFailure(text)) b.addAction(0, "Diagnostic", act(ctx, 1) { putExtra("screen", Screen.Diag.name) })
                    if (LastFile.file(ctx) != null) {
                        b.addAction(0, "Réimprimer", act(ctx, 2) { putExtra("reprint", true) })
                        LastFile.uri(ctx)?.let { u ->
                            val share = Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType(LastFile.mime(ctx)).putExtra(Intent.EXTRA_STREAM, u)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                "Partager",
                            )
                            b.addAction(0, "Partager", PendingIntent.getActivity(ctx, 503, share, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                        }
                    }
                }
                else -> {
                    if (isFailure(text)) b.addAction(0, "Diagnostic", act(ctx, 1) { putExtra("screen", Screen.Diag.name) })
                    b.addAction(0, "Documents", act(ctx, 4) { putExtra("screen", Screen.History.name) })
                    b.addAction(0, "Ouvrir", act(ctx, 5) { putExtra("screen", sc.name) })
                }
            }
            NotificationManagerCompat.from(ctx).notify(Notif.JOB, b.build())
        }
    }
}

// =====================================================================
// Tuile « Copier »
// =====================================================================

class CopyTile : android.service.quicksettings.TileService() {
    override fun onClick() {
        super.onClick()
        val i = Intent(this, MainActivity::class.java).putExtra("screen", Screen.Copy.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 41, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}

// =====================================================================
// Diagnostic
// =====================================================================

data class Check(val label: String, val ok: Boolean?, val detail: String, val fix: String? = null, val action: Screen? = null)

suspend fun runDiag(ctx: Context, ip: String, onStep: (List<Check>) -> Unit): List<Check> = withContext(Dispatchers.IO) {
    val out = mutableListOf<Check>()
    fun add(c: Check) { out += c; onStep(out.toList()) }
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    val wifi = cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    add(Check("Wi-Fi du téléphone", wifi, if (wifi) "Connecté" else "Non connecté", if (!wifi) "Activez le Wi-Fi, même réseau que l'imprimante." else null))
    if (ip.isBlank()) {
        add(Check("Adresse de l'imprimante", false, "Non configurée", "Recherchez-la dans les réglages.", Screen.Settings))
        return@withContext out
    }
    add(Check("Adresse de l'imprimante", true, ip))
    val web = portOpen(ip, 80, 1500)
    val lpd = portOpen(ip, 515, 1500)
    val reach = web || lpd
    add(Check(
        "Imprimante joignable", reach, if (reach) "Répond (${listOfNotNull(if (web) "web" else null, if (lpd) "LPD" else null).joinToString(", ")})" else "Aucune réponse",
        if (!reach) "Allumée ? Même Wi-Fi ? L'adresse a peut-être changé : relancez la recherche." else null, if (!reach) Screen.Settings else null,
    ))
    val bjnp = runCatching { Bjnp.deviceId(ip) }.getOrNull()
    add(Check("Protocole Canon (BJNP 8611)", bjnp != null, bjnp?.let { Bjnp.fields(it).firstOrNull { f -> f.first == "MDL" || f.first == "MODEL" }?.second ?: "OK" } ?: "Pas de réponse",
        if (bjnp == null) "Redémarrez l'imprimante ; vérifiez qu'aucun pare-feu ne bloque l'UDP." else null))
    val scan = portOpen(ip, 8612, 1500)
    add(Check("Scanner (BJNP 8612)", scan, if (scan) "Disponible" else "Pas de réponse", if (!scan) "Scanner occupé ou en veille : réessayez dans 1 min." else null))
    add(Check("Pilote intégré", Gutenprint.available, if (Gutenprint.available) "Chargé" else "Absent de cette version",
        if (!Gutenprint.available) "Utilisez « Service Android » ou « Canon PRINT »." else null))
    val ipp = portOpen(ip, 631, 1000)
    add(Check("Impression directe (IPP 631)", if (ipp) true else null, if (ipp) "Disponible" else "Non proposée par ce modèle (normal sur G3000)"))
    val notif = Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    add(Check("Notifications", notif, if (notif) "Autorisées" else "Refusées", if (!notif) "Autorisez-les dans les paramètres Android (fin de traitement, encre)." else null))
    val waiting = Later.list(ctx).size
    if (waiting > 0) add(Check("Impressions en attente", null, "$waiting document(s)", "Elles partiront dès que l'imprimante répond."))
    out
}

@Composable
fun DiagScreen(m: Modifier, ip: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var checks by remember { mutableStateOf<List<Check>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var run by remember { mutableIntStateOf(0) }
    LaunchedEffect(run) {
        busy = true; checks = emptyList()
        runDiag(ctx, ip) { l -> scope.launch { checks = l } }.also { checks = it }
        busy = false
    }
    ActionScreen(m, bottom = {
        BigButton("Relancer le diagnostic", Icons.Filled.Refresh, Brand.Info, busy = busy) { run++ }
    }) {
        Hero(
            "Diagnostic",
            when { busy -> "Vérification en cours…"; checks.any { it.ok == false } -> "${checks.count { it.ok == false }} problème(s) trouvé(s)"; else -> "Tout fonctionne" },
            Icons.Filled.MedicalServices, Brand.Info,
        )
        checks.forEach { c ->
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        when (c.ok) { true -> Icons.Filled.CheckCircle; false -> Icons.Filled.Error; null -> Icons.Filled.Info },
                        when (c.ok) { true -> "OK"; false -> "Problème"; null -> "Information" },
                        tint = when (c.ok) { true -> Color(0xFF16A34A); false -> MaterialTheme.colorScheme.error; null -> MaterialTheme.colorScheme.outline },
                    )
                    Column(Modifier.padding(start = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(c.label, fontWeight = FontWeight.SemiBold)
                        Hint(c.detail)
                        c.fix?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        c.action?.let { a -> OutlinedButton(onClick = { Nav.go(a) }) { Text("Ouvrir ${a.title}") } }
                    }
                }
            }
        }
        if (busy) SkeletonRows(2)
        val waiting = Later.count
        if (waiting > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { Later.kick(ctx) }) { Text("Imprimer les $waiting en attente") }
            TextButton(onClick = { Later.clear(ctx) }) { Text("Les annuler") }
        }
    }
}

// =====================================================================
// Recherche globale
// =====================================================================

data class Find(val title: String, val sub: String, val icon: ImageVector, val screen: Screen, val keys: String)

val FIND_INDEX = listOf(
    Find("Imprimer", "PDF, photos, préréglages", Icons.Filled.Print, Screen.Print, "impression fichier pdf photo planche recto verso livret affiche filigrane"),
    Find("Copier", "Document, carte ID, photo", Icons.Filled.Print, Screen.Copy, "copie photocopie carte identité lot"),
    Find("Numériser", "PDF, JPEG, OCR", Icons.Filled.Search, Screen.Scan, "scan scanner numérisation ocr texte livre documents multiples"),
    Find("Documents", "Scans et copies enregistrés", Icons.Filled.Folder, Screen.History, "fichiers enregistrés fusion partager"),
    Find("Journal d'impression", "Réimprimer un document", Icons.AutoMirrored.Filled.ReceiptLong, Screen.Journal, "historique réimprimer dernier"),
    Find("Entretien", "Nettoyage, test des buses", Icons.Filled.Build, Screen.Maintenance, "buses têtes nettoyage alignement bouchage purge"),
    Find("Encre", "Niveaux, état", Icons.Filled.WaterDrop, Screen.Ink, "encre niveaux réservoir"),
    Find("File d'attente", "Tâches, vider la file", Icons.Filled.HourglassEmpty, Screen.Queue, "file tâches annuler vider bloqué"),
    Find("Diagnostic", "Wi-Fi, ports, pilote", Icons.Filled.MedicalServices, Screen.Diag, "problème panne connexion réseau introuvable erreur"),
    Find("Calendrier photo", "Mural, bureau, poche", Icons.Filled.CalendarMonth, Screen.Calendar, "calendrier année mois photos"),
    Find("Cartes, affiches", "Vœux, faire-part, collages", Icons.Filled.Palette, Screen.Studio, "carte voeux faire-part invitation affiche collage visite qr"),
    Find("Papeterie", "Ligné, carreaux, partitions", Icons.Filled.ViewModule, Screen.Stationery, "papier ligné carreaux seyès partition"),
    Find("Enveloppes et étiquettes", "Publipostage CSV", Icons.Filled.Mail, Screen.Mail, "enveloppe étiquette adresse csv courrier"),
    Find("Remplir un PDF", "Texte, signature", Icons.Filled.EditNote, Screen.PdfFill, "signer signature formulaire tampon"),
    Find("Statistiques", "Pages, impressions", Icons.Filled.BarChart, Screen.Stats, "compteurs statistiques pages"),
    Find("Infos imprimante", "Modèle, compteurs", Icons.Filled.Info, Screen.Info, "modèle numéro série firmware"),
    Find("Réglages", "Imprimantes, adresse IP", Icons.Filled.Settings, Screen.Settings, "ip adresse imprimante profil wi-fi"),
    Find("Étalonnage", "Réglages → Étalonnage", Icons.Filled.Settings, Screen.Calib, "étalonnage couleurs mire calibration taille réelle"),
    Find("Réglage du pilote", "Gutenprint", Icons.Filled.Settings, Screen.GpTune, "pilote gutenprint marges densité"),
    Find("Alertes et rappels", "Réglages → Alertes", Icons.Filled.Settings, Screen.Settings, "alerte notification rappel bouchage encre faible"),
    Find("Thème, couleurs, mode simple", "Réglages → Affichage", Icons.Filled.Settings, Screen.Settings, "thème sombre clair material you vibrations simple expert"),
    Find("Sauvegarde des réglages", "Réglages → Sauvegarde", Icons.Filled.Settings, Screen.Settings, "sauvegarde restaurer export json"),
)

@Composable
fun SearchScreen(m: Modifier) {
    val ctx = LocalContext.current
    var q by keep("Search.q") { mutableStateOf("") }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    val docs by produceState<List<Saved>?>(null) { value = withContext(Dispatchers.IO) { SavedFiles.list(ctx) } }
    val journal = remember { Journal.list(ctx) }
    val t = q.trim()
    val words = t.lowercase().split(' ').filter { it.isNotBlank() }
    fun hit(s: String) = words.all { s.lowercase().contains(it) }
    val fn = if (words.isEmpty()) FIND_INDEX else FIND_INDEX.filter { hit(it.title + " " + it.sub + " " + it.keys) }
    val dl = if (words.isEmpty()) emptyList() else docs.orEmpty().filter { hit(it.name) || hit(OcrIndex.get(ctx, it.uri)) }.take(20)
    val jl = if (words.isEmpty()) emptyList() else journal.filter { hit(it.name) }.take(10)
    LazyColumn(m.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            OutlinedTextField(
                q, { q = it }, Modifier.fillMaxWidth().focusRequester(fr), singleLine = true,
                placeholder = { Text("Fonction, réglage, texte d'un document…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
            )
            Spacer(Modifier.height(8.dp))
        }
        if (fn.isNotEmpty()) item { Label("Fonctions et réglages") }
        items(fn, key = { "f" + it.title }) { f ->
            ListItem(
                headlineContent = { Text(f.title) }, supportingContent = { Text(f.sub) }, leadingContent = { Icon(f.icon, null) },
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { Nav.go(f.screen) },
            )
        }
        if (dl.isNotEmpty()) item { Label("Documents") }
        items(dl, key = { "d" + it.uri }) { d ->
            ListItem(
                headlineContent = { Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(DateUtils.getRelativeTimeSpanString(d.date).toString()) },
                leadingContent = { Icon(Icons.Filled.Description, null) },
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { SavedFiles.open(ctx, d) },
            )
        }
        if (jl.isNotEmpty()) item { Label("Impressions") }
        items(jl, key = { "j" + it.id }) { e ->
            ListItem(
                headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("Réimprimer · " + DateUtils.getRelativeTimeSpanString(e.id)) },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, null) },
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable {
                    ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("reprintId", e.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
                },
            )
        }
        if (words.isNotEmpty() && docs == null) item { SkeletonRows(2) }
        if (words.isNotEmpty() && fn.isEmpty() && dl.isEmpty() && jl.isEmpty() && docs != null) item { Hint("Aucun résultat pour « $t ».") }
    }
}

// =====================================================================
// Accueil personnalisable
// =====================================================================

enum class HomeTile(val label: String, val sub: String, val icon: ImageVector, val colors: List<Color>, val screen: Screen) {
    Maintenance("Entretien", "Nettoyage, buses", Icons.Filled.Build, Brand.Care, Screen.Maintenance),
    Ink("Encre", "Niveaux", Icons.Filled.WaterDrop, Brand.Ink, Screen.Ink),
    Queue("File", "Tâches", Icons.Filled.HourglassEmpty, Brand.Queue, Screen.Queue),
    Calendar("Calendrier", "Photo, mural", Icons.Filled.CalendarMonth, Brand.Calendar, Screen.Calendar),
    Studio("Cartes, affiches", "Vœux, collages", Icons.Filled.Palette, Brand.Studio, Screen.Studio),
    Stationery("Papeterie", "Ligné, carreaux", Icons.Filled.ViewModule, Brand.Docs, Screen.Stationery),
    Mail("Courrier", "Enveloppes", Icons.Filled.Mail, Brand.Docs, Screen.Mail),
    PdfFill("Remplir PDF", "Signature", Icons.Filled.EditNote, Brand.Docs, Screen.PdfFill),
    Journal("Journal", "Réimprimer", Icons.AutoMirrored.Filled.ReceiptLong, Brand.Print, Screen.Journal),
    Diag("Diagnostic", "Connexion", Icons.Filled.MedicalServices, Brand.Info, Screen.Diag),
    Info("Infos", "Modèle", Icons.Filled.Info, Brand.Info, Screen.Info),
    Stats("Statistiques", "Pages", Icons.Filled.BarChart, Brand.Info, Screen.Stats),
    Settings("Réglages", "Imprimantes", Icons.Filled.Settings, Brand.Settings, Screen.Settings),
}

object HomeLayout {
    private val DEFAULT = listOf(
        HomeTile.Maintenance, HomeTile.Ink, HomeTile.Queue, HomeTile.Calendar, HomeTile.Studio,
        HomeTile.Stationery, HomeTile.Mail, HomeTile.PdfFill, HomeTile.Journal,
    )

    fun visible(p: PrinterPrefs): List<HomeTile> {
        val s = p.str("homeTiles", "")
        if (s.isBlank()) return DEFAULT
        return s.split(',').mapNotNull { n -> runCatching { HomeTile.valueOf(n) }.getOrNull() }
    }

    fun set(p: PrinterPrefs, l: List<HomeTile>) = p.setStr("homeTiles", l.joinToString(",") { it.name }.ifEmpty { "Settings" })
}

/** Personnalisation : afficher/masquer, monter/descendre. */
@Composable
fun HomeEditor(prefs: PrinterPrefs, onClose: (List<HomeTile>) -> Unit) {
    var vis by remember { mutableStateOf(HomeLayout.visible(prefs)) }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = { HomeLayout.set(prefs, vis); onClose(vis) }) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 32.dp).verticalScroll(rememberScrollState())) {
            Text("Personnaliser l'accueil", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Hint("Cochez les tuiles à afficher ; flèches pour l'ordre. Les autres restent dans « Plus ».")
            Spacer(Modifier.height(8.dp))
            val order = vis + HomeTile.entries.filter { it !in vis }
            order.forEach { t ->
                val on = t in vis
                val i = vis.indexOf(t)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { c -> vis = if (c) vis + t else vis - t })
                    Icon(t.icon, null, tint = t.colors[0])
                    Text(t.label, Modifier.padding(start = 12.dp).weight(1f))
                    IconButton(enabled = on && i > 0, onClick = { vis = vis.toMutableList().apply { add(i - 1, removeAt(i)) } }) {
                        Icon(Icons.Filled.ArrowUpward, "Monter ${t.label}")
                    }
                    IconButton(enabled = on && i in 0 until vis.size - 1, onClick = { vis = vis.toMutableList().apply { add(i + 1, removeAt(i)) } }) {
                        Icon(Icons.Filled.ArrowDownward, "Descendre ${t.label}")
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { prefs.setStr("homeTiles", ""); vis = HomeLayout.visible(prefs) }) { Text("Par défaut") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { HomeLayout.set(prefs, vis); onClose(vis) }) { Text("Terminé") }
            }
        }
    }
}

// =====================================================================
// Fusion de documents en un PDF
// =====================================================================

/** Pages PDF rendues à 150 dpi, images ajustées sur A4. */
fun mergePdf(ctx: Context, files: List<Saved>, out: java.io.OutputStream) {
    val doc = PdfDocument()
    var n = 0
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    try {
        files.forEach { s ->
            if (s.mime == "application/pdf") {
                ctx.contentResolver.openFileDescriptor(s.uri, "r")?.use { fd ->
                    PdfRenderer(fd).use { r ->
                        for (i in 0 until r.pageCount) r.openPage(i).use { pg ->
                            val b = Bitmap.createBitmap(pg.width * 150 / 72, pg.height * 150 / 72, Bitmap.Config.ARGB_8888)
                            b.eraseColor(android.graphics.Color.WHITE)
                            pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            val p = doc.startPage(PdfDocument.PageInfo.Builder(pg.width, pg.height, ++n).create())
                            p.canvas.drawBitmap(b, null, RectF(0f, 0f, pg.width.toFloat(), pg.height.toFloat()), paint)
                            doc.finishPage(p); b.recycle()
                        }
                    }
                }
            } else {
                val raw = ctx.contentResolver.openInputStream(s.uri)?.use { it.readBytes() } ?: return@forEach
                val b = Images.decode(raw, 2480) ?: return@forEach
                val land = b.width > b.height
                val w = if (land) 842f else 595f
                val h = if (land) 595f else 842f
                val p = doc.startPage(PdfDocument.PageInfo.Builder(w.toInt(), h.toInt(), ++n).create())
                val k = minOf(w / b.width, h / b.height)
                val dw = b.width * k; val dh = b.height * k
                p.canvas.drawBitmap(b, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), paint)
                doc.finishPage(p); b.recycle()
            }
        }
        if (n == 0) throw IOException("aucune page lisible")
        doc.writeTo(out)
    } finally { doc.close() }
}
