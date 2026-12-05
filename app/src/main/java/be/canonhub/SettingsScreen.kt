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

// ---------- Réglages ----------

@Composable
fun SettingsScreen(m: Modifier, prefs: PrinterPrefs, ip: String, onSave: (String) -> Unit, onGpTune: () -> Unit = {}, onCalib: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(ip) }
    var name by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    KeepAwake(busy)
    var searching by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Discovery.Found>>(emptyList()) }
    var profiles by remember { mutableStateOf(prefs.profiles) }
    var inkAlert by remember { mutableStateOf(prefs.inkAlert) }
    var threshold by remember { mutableIntStateOf(prefs.inkThreshold) }
    var clog by remember { mutableStateOf(prefs.clogReminder) }
    var clogDays by remember { mutableIntStateOf(prefs.clogDays) }
    var tree by remember { mutableStateOf(prefs.exportTree) }
    var autoClass by remember { mutableStateOf(prefs.autoClass) }
    var calibSet by remember { mutableStateOf(!Calib.state.isDefault()) }
    var gpTuned by remember { mutableStateOf(!Gutenprint.tune(ctx).isDefault()) }
    var wizard by remember { mutableStateOf(false) }
    if (wizard) CalibWizard(ip, prefs) {
        wizard = false; calibSet = !Calib.state.isDefault(); gpTuned = !Gutenprint.tune(ctx).isDefault()
    }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            prefs.exportTree = u.toString(); tree = u.toString()
        }
    }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) msg = "Notifications refusées : les alertes ne s'afficheront pas."
    }
    fun askNotif() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Column(m.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section("Imprimante", Icons.Filled.Wifi, sub = "Même Wi-Fi que le téléphone") {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Adresse IP (ex. 192.168.1.50)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(modifier = Modifier.weight(1f), onClick = { onSave(text.trim()); msg = "Enregistré" }) { Text("Enregistrer") }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    enabled = !busy && text.isNotBlank(),
                    onClick = {
                        scope.launch {
                            busy = true; msg = "Test en cours (≈10 s)…"
                            msg = try { Diag.run(ctx, text.trim()) } catch (e: Exception) { "Test impossible : ${e.message}" }
                            busy = false
                        }
                    },
                ) { Text("Tester") }
            }
            OutlinedButton(
                enabled = !searching,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        searching = true; msg = "Recherche sur le Wi-Fi…"
                        found = try { Discovery.search(ctx) } catch (e: Exception) { emptyList() }
                        msg = if (found.isEmpty()) "Aucune imprimante trouvée. Saisissez l'adresse à la main." else ""
                        searching = false
                    }
                },
            ) { Text(if (searching) "Recherche…" else "Rechercher l'imprimante") }
            if (busy || searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            found.forEach { f ->
                Card(
                    onClick = {
                        text = f.ip; onSave(f.ip)
                        prefs.addProfile(f.name, f.ip); profiles = prefs.profiles
                        prefs.applyHints(f)
                        msg = "Enregistré : ${f.ip}"
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(f.name, fontWeight = FontWeight.Bold)
                        Text(f.ip)
                        Hint(f.summary())
                    }
                }
            }
            if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodyMedium)
        }

        Section("Mes imprimantes", Icons.Filled.Bookmark, sub = "Bascule rapide depuis l'accueil") {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nom (ex. Bureau)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = {
                prefs.addProfile(name, text); profiles = prefs.profiles; name = ""
            }) { Text("Ajouter l'adresse ci-dessus") }
            profiles.forEach { p ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            if (p.ip == ip) Pill("Active", MaterialTheme.colorScheme.primary)
                        }
                        Hint(p.ip)
                    }
                    TextButton(onClick = { text = p.ip; onSave(p.ip) }) { Text("Utiliser") }
                    TextButton(onClick = { prefs.removeProfile(p.ip); profiles = prefs.profiles }) { Text("Suppr.") }
                }
            }
        }

        Section(
            "Étalonnage", Icons.Filled.Build,
            sub = if (!calibSet) "Réglages par défaut" else "Corrections enregistrées",
            trailing = { TextButton(onClick = onCalib) { Text("Ouvrir") } },
        ) {
            Hint("Imprime une mire, la relit au scanner et ajuste taille réelle, blancs, gris et couleurs.")
            Button(onClick = { wizard = true }, modifier = Modifier.fillMaxWidth()) { Text("Assistant d'étalonnage complet") }
            if (calibSet) {
                TextButton(onClick = { Calib.reset(ctx); calibSet = false; msg = "Étalonnage remis par défaut." }) {
                    Text("Réinitialiser par défaut")
                }
            }
        }

        Section(
            "Réglage du pilote intégré", Icons.Filled.Print, sub = if (gpTuned) "Réglages personnalisés" else "Réglages par défaut",
            trailing = { TextButton(onClick = onGpTune) { Text("Ouvrir") } },
        ) {
            Hint("En cas de problème d'impression avec le pilote Gutenprint. Page d'essai et paramétrage automatique inclus.")
            if (gpTuned) {
                TextButton(onClick = { Gutenprint.saveTune(ctx, Gutenprint.Tune()); gpTuned = false; msg = "Réglages du pilote remis par défaut." }) {
                    Text("Réinitialiser par défaut")
                }
            }
        }

        Section("Classement automatique", Icons.Filled.Bookmark, sub = "Type, dossier et nom proposés à l'enregistrement") {
            Toggle("Activer", autoClass) { autoClass = it; prefs.autoClass = it }
            Hint("Analyse sur le téléphone (OCR ML Kit + mots-clés), sans IA en ligne. Vous validez ou corrigez avant chaque enregistrement.")
        }

        Section("Copie automatique", Icons.Filled.Bookmark, sub = if (tree.isBlank()) "Désactivée" else "Vers : ${Export.label(tree)}") {
            Hint("Chaque PDF ou JPEG enregistré est aussi copié dans ce dossier (Drive, carte SD, dossier synchronisé…).")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(modifier = Modifier.weight(1f), onClick = { treePicker.launch(null) }) { Text("Choisir le dossier") }
                if (tree.isNotBlank()) {
                    TextButton(onClick = {
                        runCatching {
                            ctx.contentResolver.releasePersistableUriPermission(
                                Uri.parse(tree), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                            )
                        }
                        prefs.exportTree = ""; tree = ""
                    }) { Text("Désactiver") }
                }
            }
        }

        Section("Alertes", Icons.Filled.Notifications, sub = "Vérification toutes les 12 h environ") {
            Toggle("Rappel anti-bouchage", clog) {
                clog = it; prefs.clogReminder = it
                if (it) askNotif()
            }
            if (clog) {
                Hint("Propose un test des buses après $clogDays jours sans impression.")
                Slider(
                    value = clogDays.toFloat(),
                    onValueChange = { clogDays = it.toInt(); prefs.clogDays = clogDays },
                    valueRange = 3f..21f,
                    steps = 17,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Toggle("Encre faible (IPP)", inkAlert) {
                inkAlert = it; prefs.inkAlert = it
                if (it) askNotif()
            }
            if (inkAlert) {
                Hint("Seuil : $threshold %. Sans effet si l'imprimante ne donne pas ses niveaux.")
                Slider(
                    value = threshold.toFloat(),
                    onValueChange = { threshold = it.toInt(); prefs.inkThreshold = threshold },
                    valueRange = 5f..50f,
                    steps = 8,
                )
            }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { WatchWorker.now(ctx); msg = "Vérification lancée." }) { Text("Vérifier maintenant") }
            Hint("Widget « Canon : encre » disponible sur l'écran d'accueil.")
        }

        ErgoSettings(prefs)

        AutoSettings(prefs)

        BackupSection()

        TransferSection()

        UpdateSection()

        ErrorsSection()

    }
}

/** Journal des erreurs : lecture, partage (texte), effacement. */
@Composable
private fun ErrorsSection() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(ErrLog.text()) }
    var open by remember { mutableStateOf(false) }
    val n = text.lines().count { it.isNotBlank() && it.startsWith(" ").not() && "[" in it }
    Section("Journal des erreurs", Icons.Filled.Build, sub = if (n == 0) "Aucune erreur" else "$n erreur(s) enregistrée(s)") {
        Hint("Erreurs réseau, pilote, scan et plantages. Utile pour signaler un problème.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(modifier = Modifier.weight(1f), onClick = { text = ErrLog.text(); open = !open }) { Text(if (open) "Masquer" else "Afficher") }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                val i = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Imprimo : journal des erreurs")
                    .putExtra(Intent.EXTRA_TEXT, ErrLog.text())
                ctx.startActivity(Intent.createChooser(i, "Partager le journal"))
            }) { Text("Partager") }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = { ErrLog.clear(); text = ErrLog.text() }) { Text("Effacer") }
        }
        if (open) Text(text.lines().takeLast(60).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
    }
}

/** Sauvegarde et restauration de tous les paramètres (fichier JSON). */
@Composable
private fun BackupSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bmsg by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<org.json.JSONObject?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) scope.launch {
            bmsg = try { withContext(Dispatchers.IO) { Backup.export(ctx, u) } } catch (e: Exception) { "Sauvegarde impossible : ${e.message}" }
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            try { pending = withContext(Dispatchers.IO) { Backup.read(ctx, u) } } catch (e: Exception) { bmsg = "Restauration impossible : ${e.message}" }
        }
    }
    pending?.let { o ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Restaurer les réglages ?") },
            text = { Text(Backup.describe(o) + "\nL'appli va redémarrer.") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { Backup.restore(ctx, o) }
                            Backup.restart(ctx)
                        } catch (e: Exception) { bmsg = "Restauration impossible : ${e.message}" }
                    }
                }) { Text("Restaurer") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Annuler") } },
        )
    }
    Section("Sauvegarde des réglages", Icons.Filled.SettingsBackupRestore, sub = "Tous les paramètres dans un fichier") {
        Hint("Imprimantes, pilote, étalonnage, référence des buses, alertes, préférences. Projets et documents non inclus.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(modifier = Modifier.weight(1f), onClick = { saver.launch(Backup.suggestedName()) }) { Text("Sauvegarder") }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = { opener.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) { Text("Restaurer") }
        }
        if (bmsg.isNotEmpty()) Text(bmsg, style = MaterialTheme.typography.bodyMedium)
    }
}

/** État lu par BJNP (identifiant Canon), quand IPP est absent. */
@Composable
fun BjnpState(ip: String) {
    val rows by androidx.compose.runtime.produceState<List<Pair<String, String>>?>(null, ip) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { Bjnp.fields(Bjnp.deviceId(ip)) }.getOrDefault(emptyList())
        }
    }
    val r = rows ?: return
    if (r.isEmpty()) return
    val labels = mapOf("MFG" to "Fabricant", "MDL" to "Modèle", "CMD" to "Langages", "DES" to "Description", "STS" to "État", "VER" to "Version")
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("État BJNP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            r.forEach { (k, v) ->
                Text(labels[k] ?: k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(v, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
