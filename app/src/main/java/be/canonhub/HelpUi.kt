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
