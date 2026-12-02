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

// ---------- Encre et état ----------

private fun reasonLabel(r: String): String {
    val base = r.removeSuffix("-error").removeSuffix("-warning").removeSuffix("-report")
    return when (base) {
        "media-empty", "media-needed" -> "Plus de papier"
        "media-jam" -> "Bourrage papier"
        "marker-supply-low" -> "Encre faible"
        "marker-supply-empty" -> "Cartouche vide"
        "cover-open" -> "Capot ouvert"
        "offline" -> "Hors ligne"
        "paused" -> "En pause"
        else -> base
    }
}

@Composable
fun InkScreen(m: Modifier, prefs: PrinterPrefs, ip: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<Ipp.Info?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            loading = true; err = null
            try {
                val i = Ipp.query(ip)
                info = i
                prefs.lastInk = Ipp.inkText(i)
                InkWidget.update(ctx)
            } catch (e: Exception) {
                err = e.message ?: "Erreur"
            }
            loading = false
        }
    }
    LaunchedEffect(ip) { load() }

    Column(m.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        info?.let { i ->
            Section(i.model, Icons.Filled.Print, sub = "État : ${i.state}") {
                if (i.message.isNotBlank()) Hint(i.message)
                i.reasons.forEach { Pill(reasonLabel(it), MaterialTheme.colorScheme.error) }
            }
            Section("Niveaux d'encre", Icons.Filled.WaterDrop) {
                if (i.inks.isEmpty()) Hint("Cette imprimante ne communique pas ses niveaux d'encre.")
                i.inks.forEach { ink ->
                    val c = ink.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ink.name, Modifier.weight(1f))
                        Text(if (ink.level in 0..100) "${ink.level} %" else "?", fontWeight = FontWeight.SemiBold)
                    }
                    LinearProgressIndicator(
                        progress = { (ink.level.coerceIn(0, 100)) / 100f },
                        color = c,
                        trackColor = c.copy(alpha = 0.15f),
                        modifier = Modifier.fillMaxWidth().height(10.dp),
                    )
                }
            }
        }
        if (err != null) {
            Section(
                "Niveaux d'encre", Icons.Filled.WaterDrop, sub = "Non communiqués par le réseau",
                trailing = { Pill("Contrôle visuel", MaterialTheme.colorScheme.secondary) },
            ) {
                Hint("La G3000 n'a pas de capteur réseau des réservoirs : regardez les fenêtres à l'avant.")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("Noir" to Color(0xFF212121), "Cyan" to Color(0xFF00ACC1), "Magenta" to Color(0xFFD81B60), "Jaune" to Color(0xFFFDD835))
                        .forEach { (n, c) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(28.dp, 44.dp).background(c, MaterialTheme.shapes.small))
                                Text(n, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                }
                Hint("Rechargez avant le repère inférieur : un réservoir trop vide fait entrer de l'air dans les buses.")
            }
            BjnpState(ip)
        }
        OutlinedButton(onClick = { load() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text("Actualiser") }
    }
}
