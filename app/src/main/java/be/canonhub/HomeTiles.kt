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
