package be.canonhub

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Réglages : entretien préventif, notifications d'impression, profil du scan 1 clic. */
@Composable
fun AutoSettings(prefs: PrinterPrefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var keep by remember { mutableStateOf(KeepFresh.enabled(prefs)) }
    var keepDays by remember { mutableIntStateOf(KeepFresh.days(prefs)) }
    var notif by remember { mutableStateOf(prefs.bool("notifPrint", true)) }

    Section("Automatismes", Icons.Filled.Autorenew, sub = "Entretien et suivi des impressions") {
        Switcher("Entretien préventif", keep, "Petite page de couleurs après $keepDays jours sans impression (pilote intégré, A4 ordinaire).") {
            keep = it; prefs.setBool("keepFresh", it)
        }
        if (keep) {
            Slider(
                value = keepDays.toFloat(),
                onValueChange = { keepDays = it.toInt(); prefs.setInt("keepDays", keepDays) },
                valueRange = 3f..21f, steps = 17,
            )
            Hint(if (Gutenprint.available) "Imprimante allumée et papier dans le bac : sinon, nouvel essai 12 h plus tard."
                else "Pilote intégré absent de cette version : entretien préventif impossible.")
        }
        Switcher("Notifications d'impression", notif, "Fin d'impression, bourrage, plus de papier, imprimante injoignable.") {
            notif = it; prefs.setBool("notifPrint", it)
        }
    }

    var f by remember { mutableStateOf(QuickScan.load(prefs)) }
    fun set(n: QuickScan.Profile) { f = n; QuickScan.save(prefs, n) }
    var tile by remember { mutableStateOf(prefs.bool("tileQuick", false)) }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Section("Scan 1 clic", Icons.Filled.DocumentScanner, sub = "${f.area.label} · ${f.dpi} dpi · ${f.type.label}", accent = Brand.Scan[0]) {
        ScanOptions(f.area, { set(f.copy(area = it)) }, f.dpi, { set(f.copy(dpi = it)) }, f.color, { set(f.copy(color = it)) })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutType.entries.forEach { t ->
                FilterChip(selected = f.type == t, onClick = { set(f.copy(type = t)) }, label = { Text(t.label) })
            }
        }
        Switcher("Redresser", f.straight) { set(f.copy(straight = it)) }
        Switcher("Partager après le scan", f.share, "Sinon : enregistré dans Documents.") { set(f.copy(share = it)) }
        Switcher("Tuile des réglages rapides", tile, "La tuile « Numériser » lance directement ce scan.") {
            tile = it; prefs.setBool("tileQuick", it)
        }
        Hint("Aussi par appui long sur l'icône de l'appli : « Scan 1 clic ».")
        OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch {
                busy = true; msg = "Numérisation…"
                msg = try {
                    val (u, mime, p) = QuickScan.run(ctx)
                    if (p.share) share(ctx, u, mime)
                    "Enregistré dans Documents."
                } catch (e: Exception) { "Échec : ${e.message}" }
                busy = false
            }
        }) { Text("Essayer maintenant") }
        StatusMsg(msg, busy)
    }
}
