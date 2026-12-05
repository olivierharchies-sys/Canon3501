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
