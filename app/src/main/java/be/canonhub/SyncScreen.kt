package be.canonhub

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Transfert des réglages vers / depuis un téléphone à proximité (même Wi-Fi). */
@Composable
fun TransferSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var sendCode by remember { mutableStateOf<String?>(null) }
    var sendJob by remember { mutableStateOf<Job?>(null) }
    var peers by remember { mutableStateOf<List<Transfer.Peer>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var peer by remember { mutableStateOf<Transfer.Peer?>(null) }
    var code by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    DisposableEffect(Unit) { onDispose { sendJob?.cancel() } }

    fun stopSend() { sendJob?.cancel(); sendJob = null; sendCode = null }

    sendCode?.let { c ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Envoi des réglages") },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sur l'autre téléphone : Réglages › Transfert › Recevoir, puis saisissez :")
                    Text(c.chunked(3).joinToString(" "), fontSize = 36.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Hint("Les deux téléphones doivent être sur le même Wi-Fi. Gardez cet écran ouvert.")
                    if (msg.isNotEmpty()) Text(msg)
                }
            },
            confirmButton = { TextButton(onClick = { stopSend(); msg = "" }) { Text("Terminer") } },
        )
    }

    peer?.let { p ->
        AlertDialog(
            onDismissRequest = { peer = null },
            title = { Text("Recevoir de ${p.name}") },
            text = {
                OutlinedTextField(
                    value = code, singleLine = true, label = { Text("Code à 6 chiffres") },
                    onValueChange = { v -> code = v.filter(Char::isDigit).take(6) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
            },
            confirmButton = {
                TextButton(enabled = code.length == 6, onClick = {
                    val c = code; peer = null; code = ""
                    msg = "Réception…"
                    scope.launch {
                        try { pending = Transfer.receive(p, c); msg = "" }
                        catch (e: Exception) { msg = "Réception impossible : ${e.message}" }
                    }
                }) { Text("Recevoir") }
            },
            dismissButton = { TextButton(onClick = { peer = null }) { Text("Annuler") } },
        )
    }

    pending?.let { o ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Appliquer les réglages reçus ?") },
            text = { Text(Backup.describe(o) + "\nL'appli va redémarrer.") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { Backup.restore(ctx, o) }
                            Backup.restart(ctx)
                        } catch (e: Exception) { msg = "Application impossible : ${e.message}" }
                    }
                }) { Text("Appliquer") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Annuler") } },
        )
    }

    Section("Transfert vers un autre téléphone", Icons.Filled.SwapHoriz, sub = "Copier tous les réglages sans fichier, par le Wi-Fi") {
        Hint("Même contenu que la sauvegarde. Les deux téléphones : même Wi-Fi, appli ouverte. Mot de passe de l'imprimante non transféré.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(modifier = Modifier.weight(1f), onClick = {
                val c = Transfer.newCode()
                sendCode = c; msg = ""
                sendJob = scope.launch {
                    try { Transfer.send(ctx, c) { ip -> msg = "Réglages envoyés à $ip." } }
                    catch (e: Exception) { if (sendCode != null) msg = "Envoi impossible : ${e.message}" }
                }
            }) { Text("Envoyer") }
            OutlinedButton(modifier = Modifier.weight(1f), enabled = !searching, onClick = {
                searching = true; peers = null; msg = "Recherche des téléphones…"
                scope.launch {
                    val l = runCatching { Transfer.find(ctx) }.getOrDefault(emptyList())
                    searching = false
                    when (l.size) {
                        0 -> msg = "Aucun téléphone trouvé. Sur l'autre : « Envoyer »."
                        1 -> { msg = ""; peer = l.first() }
                        else -> { msg = ""; peers = l }
                    }
                }
            }) { Text("Recevoir") }
        }
        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        peers?.let { l ->
            l.forEach { p -> OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { peers = null; peer = p }) { Text(p.name) } }
        }
        if (msg.isNotEmpty() && sendCode == null) Text(msg, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Mises à jour depuis GitHub. */
@Composable
fun UpdateSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var auto by remember { mutableStateOf(Updater.auto(ctx)) }
    var autoInst by remember { mutableStateOf(Updater.autoInstall(ctx)) }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var found by remember { mutableStateOf<Updater.Release?>(null) }
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }

    fun askPermission() = ctx.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    fun installNow(r: Updater.Release) {
        if (!Updater.canInstall(ctx)) { msg = "Autorisez l'installation d'applis, puis réessayez."; askPermission(); return }
        busy = true; progress = 0f; msg = "Téléchargement…"
        scope.launch {
            try {
                val f = Updater.download(ctx, r) { p -> progress = p }
                msg = "Installation…"
                Updater.interactive = true
                withContext(Dispatchers.IO) { Updater.install(ctx, f) }
            } catch (e: Exception) { msg = "Mise à jour impossible : ${e.message}" }
            busy = false; progress = null
        }
    }

    Section("Mises à jour", Icons.Filled.SystemUpdate, sub = "Version $version (${Updater.current(ctx)}) — depuis GitHub") {
        Toggle("Vérifier automatiquement (Wi-Fi)", auto) { auto = it; Updater.setAuto(ctx, it) }
        if (auto) Toggle("Installer sans demander", autoInst) { autoInst = it; Updater.setAutoInstall(ctx, it) }
        Hint("Installation silencieuse possible après une 1re mise à jour faite depuis l'appli (Android 12+).")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = {
                busy = true; msg = "Vérification…"; found = null
                scope.launch {
                    try {
                        found = Updater.check(ctx)
                        msg = found?.let { "Nouvelle version : ${it.name}" } ?: "L'appli est à jour."
                    } catch (e: Exception) { msg = "Vérification impossible : ${e.message}" }
                    busy = false
                }
            }) { Text("Vérifier") }
            found?.let { r -> Button(modifier = Modifier.weight(1f), enabled = !busy, onClick = { installNow(r) }) { Text("Installer") } }
        }
        progress?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth()) }
        found?.notes?.takeIf { it.isNotBlank() }?.let { Hint(it.take(400)) }
        if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodyMedium)
    }
}
