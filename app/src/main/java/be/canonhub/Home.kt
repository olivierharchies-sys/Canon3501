@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package be.canonhub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Grande tuile d'action en dégradé (Imprimer, Copier, Numériser). */
@Composable
fun ActionTile(label: String, sub: String, icon: ImageVector, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(colors))
            .drawBehind { drawCircle(Color.White.copy(alpha = 0.10f), radius = size.width * 0.55f, center = Offset(size.width, 0f)) }
            .clickable(onClick = onClick).padding(14.dp),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(46.dp).background(Color.White.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Column {
                Text(label, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(sub, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Petite tuile d'outil : pastille colorée + libellé. */
@Composable
fun ToolTile(label: String, sub: String, icon: ImageVector, colors: List<Color>, off: Boolean, modifier: Modifier, badge: Boolean = false, onClick: () -> Unit) {
    Card(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (off) Brush.linearGradient(listOf(Color.Gray, Color.DarkGray)) else Brush.linearGradient(colors)),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                if (badge) Box(Modifier.align(Alignment.TopEnd).size(12.dp).background(MaterialTheme.colorScheme.error, CircleShape))
            }
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (off) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            Text(if (off) "Non pris en charge" else sub, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Compteur d'activité (impressions, scans, copies). */
@Composable
fun Stat(value: Int, label: String, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun HomeScreen(m: Modifier, prefs: PrinterPrefs, ip: String, setIp: (String) -> Unit, go: (Screen) -> Unit, push: (Screen) -> Unit) {
    val profiles = remember { prefs.profiles }
    val live = LocalPrinter.current
    val status = live.status
    val clog = prefs.clogReminder && (daysSince(prefs.lastPrint) ?: 0L) >= prefs.clogDays
    var more by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var tiles by remember { mutableStateOf(HomeLayout.visible(prefs)) }

    Column(
        m.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // ----- État de l'imprimante -----
        val st = status
        Hero(
            st?.model?.takeIf { it.isNotBlank() } ?: "Canon G3000",
            when {
                ip.isBlank() -> "Aucune imprimante configurée"
                st == null -> "$ip · vérification…"
                st.online -> "$ip · prête"
                else -> "$ip · hors ligne"
            },
            Icons.Filled.Print, Brand.Home,
            trailing = {
                IconButton(onClick = { push(Screen.Search) }) { Icon(Icons.Filled.Search, "Rechercher", tint = Color.White) }
                if (ip.isNotBlank()) IconButton(onClick = { live.refresh() }) { Icon(Icons.Filled.Refresh, "Actualiser l'état", tint = Color.White) }
            },
        ) {
            if (ip.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                val dot = when { st == null -> Color(0xFFB0BEC5); st.online -> Color(0xFF4ADE80); else -> Color(0xFFFF6B6B) }
                Box(Modifier.size(10.dp).background(dot, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(
                    when { st == null -> "Connexion…"; st.online -> "En ligne sur le Wi-Fi"; else -> "Injoignable" },
                    color = Color.White, style = MaterialTheme.typography.labelLarge,
                )
            }
            if (profiles.size >= 2) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                profiles.forEach { p ->
                    val on = p.ip == ip
                    Text(
                        p.name,
                        Modifier.clip(CircleShape).background(Color.White.copy(alpha = if (on) 0.95f else 0.18f))
                            .clickable { setIp(p.ip) }.padding(horizontal = 14.dp, vertical = 6.dp),
                        color = if (on) Brand.Home[0] else Color.White, style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            if (clog) Row(
                Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x33FFB300)).clickable { push(Screen.Maintenance) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Warning, null, tint = Color(0xFFFFD166), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Pas d'impression depuis ${daysSince(prefs.lastPrint)} j : test des buses conseillé", color = Color.White,
                    style = MaterialTheme.typography.bodySmall)
            }
        }

        if (ip.isBlank() || st?.online == false) Section(if (ip.isBlank()) "Connexion" else "Imprimante introuvable", Icons.Filled.Settings) {
            if (ip.isBlank()) FirstRun(setIp) { push(Screen.Settings) } else FindPrinter(ip, setIp)
        }

        // ----- Actions principales -----
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val tm = Modifier.weight(1f).aspectRatio(0.82f)
            ActionTile("Imprimer", "PDF, photos", Icons.Filled.Print, Brand.Print, tm) { go(Screen.Print) }
            ActionTile("Copier", "Document, carte ID", Icons.Filled.ContentCopy, Brand.Copy, tm) { go(Screen.Copy) }
            ActionTile("Numériser", "PDF, JPEG, OCR", Icons.Filled.DocumentScanner, Brand.Scan, tm) { go(Screen.Scan) }
        }

        // ----- Réimprimer, préréglages -----
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val presets = remember { PrintPresets.saved(prefs) }
        val lastName = remember { if (LastFile.file(ctx) != null) LastFile.name(ctx) else "" }
        if (lastName.isNotBlank() || presets.isNotEmpty()) {
            Label("Raccourcis")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lastName.isNotBlank()) androidx.compose.material3.AssistChip(
                    onClick = {
                        ctx.startActivity(
                            android.content.Intent(ctx, MainActivity::class.java).putExtra("reprint", true)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        )
                    },
                    label = { Text("Réimprimer ${lastName.take(22)}", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)) },
                )
                presets.forEach { p ->
                    androidx.compose.material3.AssistChip(
                        onClick = { PendingPrint.preset = p; go(Screen.Print) },
                        label = { Text(p.name, maxLines = 1) },
                        leadingIcon = { Icon(Icons.Filled.Print, null, Modifier.size(18.dp)) },
                    )
                }
            }
        }

        // ----- Mes outils (personnalisables) -----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Label("Mes outils") }
            TextButton(onClick = { editing = true }) { Text("Personnaliser") }
        }
        (tiles.map<HomeTile, HomeTile?> { it } + null).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t ->
                    if (t == null) ToolTile("Plus", "Autres outils", Icons.Filled.MoreHoriz, Brand.Settings, false, Modifier.weight(1f)) { more = true }
                    else {
                        val off = t == HomeTile.Ink && st?.let { !it.ipp } == true
                        val badge = t == HomeTile.Maintenance && clog
                        ToolTile(t.label, if (badge) "Buses conseillé" else t.sub, t.icon, t.colors, off, Modifier.weight(1f), badge = badge) { push(t.screen) }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        // ----- Activité -----
        Card(
            Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Label("Activité depuis l'installation") }
                    TextButton(onClick = { push(Screen.Stats) }) {
                        Icon(Icons.Filled.BarChart, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Statistiques")
                    }
                }
                Row {
                    Stat(prefs.counter("prints"), "impressions", Brand.Print[0], Modifier.weight(1f))
                    Stat(prefs.counter("copies"), "copies", Brand.Copy[1], Modifier.weight(1f))
                    Stat(prefs.counter("scans"), "scans", Brand.Scan[0], Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (editing) HomeEditor(prefs) { tiles = it; editing = false }
    // « Plus » : outils masqués de l'accueil.
    if (more) androidx.compose.material3.ModalBottomSheet(onDismissRequest = { more = false }) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HomeTile.entries.filter { it !in tiles }.forEach { t ->
                androidx.compose.material3.ListItem(
                    headlineContent = { Text(t.label) },
                    supportingContent = { Text(t.sub) },
                    leadingContent = { Icon(t.icon, null, tint = t.colors[0]) },
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { more = false; push(t.screen) },
                )
            }
            androidx.compose.material3.ListItem(
                headlineContent = { Text("Personnaliser l'accueil") },
                leadingContent = { Icon(Icons.Filled.Settings, null) },
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { more = false; editing = true },
            )
        }
    }
}
