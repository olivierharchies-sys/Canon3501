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

// ---------- Entretien ----------

fun testBitmap(): Bitmap {
    val w = 1240
    val h = 1754
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(AColor.WHITE)
    val p = Paint()
    val cols = intArrayOf(AColor.CYAN, AColor.MAGENTA, AColor.YELLOW, AColor.BLACK, AColor.RED, AColor.GREEN, AColor.BLUE)
    cols.forEachIndexed { i, col ->
        p.color = col
        val top = 150f + i * 130f
        c.drawRect(100f, top, (w - 100).toFloat(), top + 100f, p)
    }
    p.color = AColor.BLACK
    p.strokeWidth = 2f
    for (i in 0 until 40) {
        val y = 1150f + i * 12f
        c.drawLine(100f, y, (w - 100).toFloat(), y, p)
    }
    p.textSize = 48f
    c.drawText("Page de test - Canon G3000", 100f, 100f, p)
    return bmp
}

@Composable
fun MCard(title: String, text: String, action: String? = null, icon: ImageVector? = null, onClick: () -> Unit = {}) {
    Section(title, icon) {
        Hint(text)
        if (action != null) OutlinedButton(onClick = onClick) { Text(action) }
    }
}

@Composable
fun MaintenanceScreen(m: Modifier, prefs: PrinterPrefs, ip: String, go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val log = remember { ToolLog(ctx) }
    var transport by remember { mutableStateOf(log.transport) }
    var busy by remember { mutableStateOf<Tool?>(null) }
    var following by remember { mutableStateOf(false) }
    KeepAwake(busy != null || following)
    var msg by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Tool?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var watch by remember { mutableStateOf("") }
    var raw by remember { mutableStateOf("") }
    var watchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val fmt = remember { java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.FRANCE) }

    fun runTool(t: Tool) {
        if (ip.isBlank()) { msg = "Renseignez d'abord l'adresse IP (Réglages)."; return }
        watchJob?.cancel(); watch = ""; raw = ""
        scope.launch {
            busy = t; msg = "${t.label} : envoi…"
            if (t.rui != null && (transport == Transport.Auto || transport == Transport.Web)) {
                var webErr: String? = null
                try {
                    watch = "lancement…"
                    val end = Rui.run(ip, prefs.ruiPassword, t) { watch = it }
                    log.mark(t); prefs.lastPrint = System.currentTimeMillis(); refresh++
                    msg = "${t.label} : lancé (Web)."; watch = end; busy = null
                    return@launch
                } catch (e: Exception) {
                    webErr = e.message; watch = ""
                }
                if (transport == Transport.Web) {
                    msg = "${t.label} : échec (Web).\n$webErr"; busy = null
                    return@launch
                }
                msg = "Web : $webErr\nEssai par les autres modes…"
            }
            val webNote = if (t.rui != null && transport == Transport.Auto) msg.substringBefore("\nEssai") + "\n" else ""
            val base = ToolWatch.snapshot(ip)
            var ok = false
            msg = try {
                val via = CanonTools.run(ip, t, if (transport == Transport.Auto && t.rui != null) Transport.Bjnp else transport, prefs.ruiPassword)
                log.mark(t); prefs.lastPrint = System.currentTimeMillis(); refresh++; ok = true
                webNote + "${t.label} : commande acceptée ($via)."
            } catch (e: Exception) {
                "${t.label} : échec.\n${e.message}\nLancez-la depuis le menu de l'imprimante."
            }
            busy = null
            if (ok) {
                val before = base?.let { Bjnp.readable(it) }
                raw = before?.let { "avant : $it" } ?: ""
                following = true
                watchJob = scope.launch {
                    try {
                        ToolWatch.follow(ip, base) { s, r -> watch = s; if (r.isNotEmpty()) raw = (before?.let { "avant : $it\n" } ?: "") + "actuel : $r" }
                    } finally { following = false }
                }
            }
        }
    }

    confirm?.let { t ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(t.label) },
            text = { Text(t.desc + "\n\nContinuer ?") },
            confirmButton = { TextButton(onClick = { confirm = null; runTool(t) }) { Text("Lancer") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Annuler") } },
        )
    }

    Column(m.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val idle = remember(refresh) { daysSince(prefs.lastPrint) }
        val late = idle != null && idle >= prefs.clogDays
        Section(
            "Utilisation", Icons.Filled.Schedule,
            sub = when (idle) {
                null -> "Aucune impression enregistrée"
                0L -> "Imprimé aujourd'hui"
                else -> "Dernière impression il y a $idle jour(s)"
            },
            accent = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            trailing = { if (late) Pill("À faire", MaterialTheme.colorScheme.error) else Pill("OK", Color(0xFF43A047)) },
        ) {
            Hint(
                if (prefs.clogReminder) "Rappel après ${prefs.clogDays} jours sans impression (Réglages)."
                else "Rappel anti-bouchage désactivé (Réglages).",
            )
            Button(enabled = busy == null, modifier = Modifier.fillMaxWidth(), onClick = { runTool(Tool.NozzleCheck) }) {
                Text("Imprimer un test des buses")
            }
        }
        NozzleAuto(ip, busy == null, print = { runTool(Tool.NozzleCheck) }, clean = { confirm = it })
        Section("Mode d'envoi", Icons.Filled.Settings, sub = "Commandes Canon par le réseau (expérimental)") {
            var pwd by remember { mutableStateOf(prefs.ruiPassword) }
            OutlinedTextField(
                value = pwd,
                onValueChange = { pwd = it.trim(); prefs.ruiPassword = pwd },
                label = { Text("Mot de passe admin (interface web)") },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Hint("Mode Web : mêmes commandes que la page https://$ip/. Champ vide : n° de série (PSE) lu sur l'imprimante. Fermez toute session ouverte dans un navigateur.")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Transport.entries.forEach { tr ->
                    FilterChip(
                        selected = transport == tr,
                        onClick = { transport = tr; log.transport = tr },
                        label = { Text(tr.label) },
                    )
                }
            }
            Hint("Si rien ne se passe, changez de mode ou utilisez le menu de l'imprimante.")
        }
        if (busy != null) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (msg.isNotEmpty()) {
            val clip = androidx.compose.ui.platform.LocalClipboardManager.current
            val ctx = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.foundation.text.selection.SelectionContainer { Text(msg) }
            TextButton(onClick = {
                clip.setText(androidx.compose.ui.text.AnnotatedString(listOf(msg, watch, raw).filter { it.isNotEmpty() }.joinToString("\n")))
                android.widget.Toast.makeText(ctx, "Message copié", android.widget.Toast.LENGTH_SHORT).show()
            }) { Text("Copier le message") }
        }
        if (watch.isNotEmpty()) Text("État : $watch", style = MaterialTheme.typography.titleSmall)
        if (watch.startsWith("en cours") || watch.startsWith("erreur imprimante")) {
            OutlinedButton(onClick = {
                scope.launch { msg = try { "Arrêt : " + Rui.cancel(ip, prefs.ruiPassword) } catch (e: Exception) { "Arrêt impossible : ${e.message}" } }
            }) { Text("Arrêter l'entretien en cours") }
        }
        if (raw.isNotEmpty()) androidx.compose.foundation.text.selection.SelectionContainer {
            Text("Imprimante :\n$raw", style = MaterialTheme.typography.bodySmall)
        }
        Text("Outils", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Tool.entries.forEach { t ->
            val last = remember(refresh) { log.last(t) }
            Section(
                t.label, Icons.Filled.Build,
                sub = if (last == 0L) "Jamais lancé depuis l'appli" else "Dernier : ${fmt.format(java.util.Date(last))}",
                accent = if (t.heavy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trailing = {
                    TextButton(enabled = busy == null, onClick = { if (t.heavy) { confirm = t } else { runTool(t) } }) { Text("Lancer") }
                },
            ) { Hint(t.desc) }
        }
        if (ip.isNotBlank()) PrinterWebSettings(ip, prefs)
        Text("Autres", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MCard(
            "Page de test (téléphone)",
            "Barres de couleur et traits fins imprimés via Android : utile si le test des buses ne part pas.",
            "Imprimer", Icons.Filled.Print,
        ) { printBitmap(ctx, "test", testBitmap()) }
        MCard("Niveaux d'encre", "À vérifier avant tout nettoyage.", "Voir les niveaux", Icons.Filled.WaterDrop) { go(Screen.Ink) }
        MCard(
            "Interface web de l'imprimante",
            "Page intégrée : état, réseau et, selon le modèle, commandes de maintenance.",
            "Ouvrir", Icons.Filled.Language,
        ) {
            if (ip.isNotBlank()) ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://$ip/")))
        }
        MCard("Service d'impression Android", "Active ou règle le module d'impression Canon / Mopria.", "Ouvrir", Icons.Filled.Settings) {
            ctx.startActivity(Intent(Settings.ACTION_PRINT_SETTINGS))
        }
        Hint(
            "Sans réponse réseau : sur l'imprimante, maintenez Stop jusqu'au nombre de clignotements voulu (1 = test des buses, 2 = nettoyage, 3 = nettoyage en profondeur) puis relâchez. Voir le manuel du modèle.",
        )
    }
}
