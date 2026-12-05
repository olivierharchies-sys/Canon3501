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
