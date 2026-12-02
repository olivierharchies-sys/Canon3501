@file:OptIn(ExperimentalMaterial3Api::class)

package be.canonhub

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Color as AColor

// ---------- File d'attente ----------

@Composable
fun QueueScreen(m: Modifier, ip: String) {
    val ctx = LocalContext.current
    val prefs = remember { PrinterPrefs(ctx) }
    val scope = rememberCoroutineScope()
    var sysJobs by remember { mutableStateOf(PrintQueue.pending(ctx)) }
    var clearing by remember { mutableStateOf(false) }
    KeepAwake(clearing)
    var done by remember { mutableStateOf(false) }
    var jobs by remember { mutableStateOf<List<Ipp.Job>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var lpd by remember { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            loading = true
            sysJobs = PrintQueue.pending(ctx)
            msg = try {
                jobs = Ipp.jobs(ip, done)
                lpd = null
                if (jobs.isEmpty()) "Aucune tâche." else ""
            } catch (e: Exception) {
                jobs = emptyList()
                // Sans IPP : état de la file par LPD (port 515).
                lpd = try {
                    withContext(Dispatchers.IO) { Lpd.status(ip) }.ifBlank { "Aucune tâche en attente." }
                } catch (e2: Exception) {
                    null
                }
                if (lpd != null) "" else "Échec : ${e.message}"
            }
            loading = false
        }
    }
    LaunchedEffect(ip, done) { load() }

    Column(m.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (lpd == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !done, onClick = { done = false }, label = { Text("En cours") })
                FilterChip(selected = done, onClick = { done = true }, label = { Text("Terminées") })
            }
        }
        Button(
            enabled = !clearing, modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            onClick = {
                clearing = true; msg = "Vidage de la file…"
                scope.launch { msg = PrintQueue.clearAll(ctx, ip, prefs.ruiPassword); clearing = false; load() }
            },
        ) { Text("Vider la file d'impression") }
        if (clearing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (sysJobs.isNotEmpty()) ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Bloquées dans Android (service d'impression)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                sysJobs.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        TextButton(onClick = { PrintQueue.openSettings(ctx) }) { Text("Tâches d'autres applis : réglages d'impression Android") }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (msg.isNotEmpty()) Text(msg)
        lpd?.let { st ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("File de l'imprimante (LPD)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(st, style = MaterialTheme.typography.bodyMedium, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                }
            }
            TextButton(onClick = {
                scope.launch {
                    msg = try {
                        val r = withContext(Dispatchers.IO) { Lpd.removeAll(ip) }
                        if (r.isBlank()) "Demande d'annulation envoyée." else r
                    } catch (e: Exception) {
                        "Annulation refusée : ${e.message}"
                    }
                    load()
                }
            }) { Text("Annuler toutes les tâches") }
            Text(
                "IPP absent : liste simplifiée fournie par l'imprimante. L'annulation dépend du firmware.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        jobs.forEach { j ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(j.name, fontWeight = FontWeight.Bold)
                        Text("n° ${j.id} · ${j.state}${if (j.user.isNotBlank()) " · ${j.user}" else ""}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (!done) {
                        TextButton(onClick = {
                            scope.launch {
                                msg = try { Ipp.cancel(ip, j.id); "Tâche ${j.id} annulée." } catch (e: Exception) { "Annulation refusée : ${e.message}" }
                                load()
                            }
                        }) { Text("Annuler") }
                    }
                }
            }
        }
        OutlinedButton(onClick = { load() }, enabled = !loading) { Text("Actualiser") }
    }
}

// ---------- Infos imprimante ----------

@Composable
fun InfoScreen(m: Modifier, ip: String) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }

    fun load() {
        scope.launch {
            loading = true; err = ""
            try {
                rows = Ipp.details(ip)
            } catch (e: Exception) {
                rows = try {
                    val labels = mapOf("MFG" to "Fabricant", "MDL" to "Modèle", "CMD" to "Langages", "DES" to "Description", "CLS" to "Classe", "VER" to "Version")
                    withContext(Dispatchers.IO) { Bjnp.fields(Bjnp.deviceId(ip)) }.map { (k, v) -> (labels[k] ?: k) to v }
                } catch (e2: Exception) {
                    err = "Échec : ${e.message}\nBJNP : ${e2.message}"; emptyList()
                }
                if (rows.isNotEmpty()) err = "IPP absent : infos limitées (protocole Canon BJNP)."
            }
            loading = false
        }
    }
    LaunchedEffect(ip) { load() }

    Column(m.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (err.isNotEmpty()) Text(err, color = if (rows.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        rows.forEach { (k, v) ->
            Column {
                Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(v, style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider()
        }
        if (!loading && rows.isNotEmpty() && rows.none { it.first == "Pages imprimées" || it.first == "Pages (total)" }) {
            Text("Compteur de pages non communiqué par l'imprimante.", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { load() }, enabled = !loading) { Text("Actualiser") }
        PrinterWebInfo(ip, PrinterPrefs(androidx.compose.ui.platform.LocalContext.current))
        AppCounters()
    }
}

/** Compteurs tenus par l'appli (l'imprimante ne donne pas les siens). */
@Composable
fun AppCounters() {
    val ctx = LocalContext.current
    val prefs = remember { PrinterPrefs(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    val since = remember(tick) { java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE).format(java.util.Date(prefs.countersSince)) }
    Section(
        "Compteurs de l'appli", Icons.Filled.Schedule, sub = "Depuis le $since",
        trailing = { TextButton(onClick = { prefs.resetCounters(); tick++ }) { Text("Remettre à 0") } },
    ) {
        listOf("Pages numérisées" to "scans", "Impressions envoyées" to "prints", "Copies" to "copies").forEach { (label, k) ->
            val n = remember(tick) { prefs.counter(k) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f))
                Text("$n", fontWeight = FontWeight.SemiBold)
            }
        }
        Hint("Impressions : envois depuis l'appli (tests et entretien inclus), pas les pages réelles.")
    }
}
