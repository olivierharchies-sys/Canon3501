package be.canonhub

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Calendar

/** Statistiques d'utilisation : pages réelles du pilote intégré, couleur/N&B, papier, par mois. */
object Usage {
    fun month(t: Long = System.currentTimeMillis()): String =
        java.text.SimpleDateFormat("yyyyMM", java.util.Locale.FRANCE).format(java.util.Date(t))

    /** Une page envoyée par le pilote intégré. */
    fun page(ctx: Context, color: Boolean, paper: String) {
        val p = PrinterPrefs(ctx)
        p.bump("pages")
        p.bump(if (color) "pcolor" else "pmono")
        p.bump("paper_" + paper.ifBlank { "A4" })
    }

    /** Les 12 derniers mois, du plus ancien au plus récent. */
    fun lastMonths(n: Int = 12): List<String> {
        val c = Calendar.getInstance()
        return (0 until n).map {
            val m = month(c.timeInMillis)
            c.add(Calendar.MONTH, -1)
            m
        }.reversed()
    }

    private val names = listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc.")
    fun label(m: String): String = names.getOrElse((m.takeLast(2).toIntOrNull() ?: 1) - 1) { m }
}

@Composable
fun StatsScreen(m: Modifier) {
    val ctx = LocalContext.current
    val p = remember { PrinterPrefs(ctx) }
    val metrics = listOf("pages" to "Pages", "prints" to "Impressions", "copies" to "Copies", "scans" to "Scans")
    var metric by remember { mutableStateOf("pages") }
    val months = remember { Usage.lastMonths() }
    val values = remember(metric) { months.map { p.monthly(it, metric) } }
    val cur = Usage.month()

    Column(m.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Hero("Statistiques", "Ce mois : ${p.monthly(cur, "pages")} page(s), ${p.monthly(cur, "scans")} scan(s)", Icons.Filled.BarChart, Brand.Info)

        Section("12 derniers mois", Icons.Filled.BarChart) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                metrics.forEach { (k, l) -> FilterChip(selected = metric == k, onClick = { metric = k }, label = { Text(l) }) }
            }
            val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(160.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                months.forEachIndexed { i, mo ->
                    val v = values[i]
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (v > 0) "$v" else "", style = MaterialTheme.typography.labelSmall)
                        Box(
                            Modifier.fillMaxWidth().height((120f * v / max).dp.coerceAtLeast(2.dp))
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (mo == cur) Brand.Print[0] else Brand.Print[0].copy(alpha = 0.45f)),
                        )
                        Text(Usage.label(mo), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
            Hint("Pages : comptées par le pilote intégré (copies comprises). Autres voies : envois seulement.")
        }

        val color = p.counter("pcolor"); val mono = p.counter("pmono")
        Section("Couleur et noir et blanc", Icons.Filled.Palette, sub = "Depuis la remise à zéro des compteurs") {
            val tot = (color + mono).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                if (color > 0) Box(Modifier.weight(color.toFloat()).fillMaxSize().background(Brand.Ink[0]))
                if (mono > 0) Box(Modifier.weight(mono.toFloat()).fillMaxSize().background(MaterialTheme.colorScheme.outline))
                if (color + mono == 0) Box(Modifier.weight(1f).fillMaxSize().background(MaterialTheme.colorScheme.outlineVariant))
            }
            Row {
                Text("Couleur : $color (${color * 100 / tot} %)", Modifier.weight(1f))
                Text("N&B : $mono (${mono * 100 / tot} %)", fontWeight = FontWeight.SemiBold)
            }
        }

        val papers = remember { p.counters("paper_").toList().sortedByDescending { it.second } }
        Section("Papier utilisé", Icons.Filled.Description, sub = "Feuilles par format") {
            if (papers.isEmpty()) Hint("Aucune page imprimée par le pilote intégré.")
            papers.forEach { (k, v) ->
                Row { Text(k, Modifier.weight(1f)); Text("$v", fontWeight = FontWeight.SemiBold) }
            }
        }
        AppCounters()
    }
}
