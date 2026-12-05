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
