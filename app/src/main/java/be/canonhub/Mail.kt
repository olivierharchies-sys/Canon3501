package be.canonhub

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Addr(
    val name: String = "", val l1: String = "", val l2: String = "",
    val zip: String = "", val city: String = "", val country: String = "",
) {
    fun lines(): List<String> = listOf(name, l1, l2, listOf(zip, city).filter { it.isNotBlank() }.joinToString(" "), country)
        .map { it.trim() }.filter { it.isNotEmpty() }
    fun blank() = lines().isEmpty()
    fun json() = JSONObject().put("n", name).put("a", l1).put("b", l2).put("z", zip).put("c", city).put("p", country)

    companion object {
        fun of(o: JSONObject) = Addr(o.optString("n"), o.optString("a"), o.optString("b"), o.optString("z"), o.optString("c"), o.optString("p"))
    }
}

/** Carnet d'adresses et expéditeur (réglages de l'appli). */
object AddrBook {
    fun load(p: PrinterPrefs): List<Addr> = runCatching {
        val a = JSONArray(p.str("addrBook", "[]"))
        (0 until a.length()).map { Addr.of(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun save(p: PrinterPrefs, l: List<Addr>) = p.setStr("addrBook", JSONArray().apply { l.forEach { put(it.json()) } }.toString())

    fun sender(p: PrinterPrefs): Addr = runCatching { Addr.of(JSONObject(p.str("addrSender", "{}"))) }.getOrDefault(Addr())
    fun setSender(p: PrinterPrefs, a: Addr) = p.setStr("addrSender", a.json().toString())
}

/** Publipostage : CSV (séparateur ; , ou tabulation), en-tête reconnu ou ordre nom, adresse, CP, ville, pays. */
object Csv {
    private fun cells(line: String, sep: Char): List<String> {
        val out = ArrayList<String>(); val cur = StringBuilder(); var q = false; var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                ch == '"' -> q = !q
                ch == sep && !q -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(ch)
            }
            i++
        }
        out += cur.toString().trim()
        return out
    }

    fun parse(text: String): List<Addr> {
        val lines = text.removePrefix("﻿").lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val first = lines[0]
        val sep = listOf(';', '\t', ',').maxBy { c -> first.count { it == c } }
        val head = cells(first, sep).map { it.lowercase() }
        fun col(vararg keys: String) = head.indexOfFirst { h -> keys.any { it in h } }
        fun isFirst(h: String) = "prénom" in h || "prenom" in h || "first" in h
        var iName = head.indexOfFirst { h -> !isFirst(h) && listOf("nom", "name", "destinataire").any { it in h } }
        var iA = col("adresse", "address", "rue", "street")
        val iB = head.indexOfFirst { it.contains("2") && (it.contains("adresse") || it.contains("address") || it.contains("compl")) }
        if (iA == iB) iA = head.indexOfFirst { (it.contains("adresse") || it.contains("address") || it.contains("rue")) && !it.contains("2") }
        var iZ = col("cp", "code", "zip", "postal")
        var iC = col("ville", "city", "localit", "commune")
        var iP = col("pays", "country")
        val hasHead = iName >= 0 || iA >= 0 || iC >= 0
        if (!hasHead) { iName = 0; iA = 1; iZ = 2; iC = 3; iP = 4 }
        // Prénom séparé : ajouté devant le nom.
        val iFirst = head.indexOfFirst { isFirst(it) }
        return lines.drop(if (hasHead) 1 else 0).map { ln ->
            val c = cells(ln, sep)
            fun g(i: Int) = if (i in c.indices) c[i] else ""
            val nm = listOf(g(iFirst).takeIf { iFirst >= 0 && iFirst != iName }.orEmpty(), g(iName)).filter { it.isNotBlank() }.joinToString(" ")
            Addr(nm, g(iA), if (iB >= 0 && iB != iA) g(iB) else "", g(iZ), g(iC), g(iP))
        }.filter { !it.blank() }
    }
}

object Courrier {
    enum class Env(val label: String, val w: Float, val h: Float) {
        DL("DL 22×11", 220f, 110f), C5("C5 22,9×16,2", 229f, 162f), C6("C6 16,2×11,4", 162f, 114f),
    }

    /** Planches d'étiquettes A4 (gabarits courants type Avery). */
    enum class Sheet(val label: String, val cols: Int, val rows: Int, val w: Float, val h: Float, val top: Float, val left: Float, val gx: Float, val gy: Float) {
        L7160("21 · 63,5×38,1 (L7160)", 3, 7, 63.5f, 38.1f, 15.15f, 7.25f, 2.5f, 0f),
        L7159("24 · 63,5×33,9 (L7159)", 3, 8, 63.5f, 33.9f, 12.9f, 6.45f, 2.5f, 0f),
        A3474("24 · 70×37 (3474)", 3, 8, 70f, 37f, 0.5f, 0f, 0f, 0f),
        L7163("14 · 99,1×38,1 (L7163)", 2, 7, 99.1f, 38.1f, 15.15f, 4.65f, 2.5f, 0f),
        L7173("10 · 99,1×57 (L7173)", 2, 5, 99.1f, 57f, 6f, 4.65f, 2.5f, 0f),
        L7651("65 · 38,1×21,2 (L7651)", 5, 13, 38.1f, 21.2f, 10.7f, 4.75f, 2.5f, 0f);
        val count get() = cols * rows
    }

    private fun font() = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; typeface = android.graphics.Typeface.SANS_SERIF }

    /** Lignes dans une case : taille réduite jusqu'à tenir en largeur et hauteur. */
    private fun block(c: Canvas, lines: List<String>, x: Float, y: Float, w: Float, h: Float, max: Float, boldFirst: Boolean = false) {
        if (lines.isEmpty()) return
        val p = font()
        var size = minOf(max, h / (lines.size * 1.3f))
        p.textSize = size
        val widest = lines.maxOf { p.measureText(it) }
        if (widest > w) size *= w / widest
        p.textSize = size
        lines.forEachIndexed { i, s ->
            p.isFakeBoldText = boldFirst && i == 0
            c.drawText(s, x, y + size * (1f + i * 1.3f), p)
        }
    }

    fun envelopes(ctx: Context, env: Env, sender: Addr?, list: List<Addr>): File =
        Gen.pdf(ctx, "enveloppes", env.w, env.h, list.size) { c, i ->
            sender?.takeIf { !it.blank() }?.let { block(c, it.lines(), 10f, 8f, env.w * 0.42f, 22f, 3.2f) }
            val bw = env.w * 0.45f
            block(c, list[i].lines(), env.w - bw - 12f, env.h * 0.48f, bw, env.h * 0.42f, 4.6f, boldFirst = true)
        }

    /** [skip] premières étiquettes déjà utilisées ; chaque adresse répétée [repeat] fois. */
    fun labels(ctx: Context, s: Sheet, list: List<Addr>, skip: Int, repeat: Int, border: Boolean): File {
        val all = List(skip) { null as Addr? } + list.flatMap { a -> List(repeat) { a } }
        val pages = (all.size + s.count - 1) / s.count
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; style = Paint.Style.STROKE; strokeWidth = 0.1f }
        return Gen.pdf(ctx, "etiquettes", 210f, 297f, pages.coerceAtLeast(1)) { c, pg ->
            for (k in 0 until s.count) {
                val a = all.getOrNull(pg * s.count + k)
                val col = k % s.cols; val row = k / s.cols
                val x = s.left + col * (s.w + s.gx); val y = s.top + row * (s.h + s.gy)
                if (border) c.drawRect(x, y, x + s.w, y + s.h, line)
                if (a != null) block(c, a.lines(), x + 4f, y + 3f, s.w - 8f, s.h - 6f, 4.2f, boldFirst = true)
            }
        }
    }
}

@Composable
private fun AddrDialog(init: Addr, title: String, save: Boolean, onDone: (Addr, Boolean) -> Unit, onCancel: () -> Unit) {
    var a by remember { mutableStateOf(init) }
    var keep by remember { mutableStateOf(save) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(a.name, { a = a.copy(name = it) }, singleLine = true, label = { Text("Nom") })
                OutlinedTextField(a.l1, { a = a.copy(l1 = it) }, singleLine = true, label = { Text("Rue et numéro") })
                OutlinedTextField(a.l2, { a = a.copy(l2 = it) }, singleLine = true, label = { Text("Complément") })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(a.zip, { a = a.copy(zip = it) }, Modifier.weight(0.4f), singleLine = true, label = { Text("CP") })
                    OutlinedTextField(a.city, { a = a.copy(city = it) }, Modifier.weight(0.6f), singleLine = true, label = { Text("Ville") })
                }
                OutlinedTextField(a.country, { a = a.copy(country = it) }, singleLine = true, label = { Text("Pays") })
                if (title != "Expéditeur") Switcher("Garder dans le carnet", keep) { keep = it }
            }
        },
        confirmButton = { TextButton(enabled = !a.blank(), onClick = { onDone(a, keep) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Annuler") } },
    )
}

@Composable
fun MailScreen(m: Modifier, onPrint: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = keepScope("Mail")
    val prefs = remember { PrinterPrefs(ctx) }
    var labels by keep("Mail.labels") { mutableStateOf(false) }
    var env by keep("Mail.env") { mutableStateOf(Courrier.Env.DL) }
    var sheet by keep("Mail.sheet") { mutableStateOf(Courrier.Sheet.L7160) }
    var book by keep("Mail.book") { mutableStateOf(AddrBook.load(prefs)) }
    var sender by keep("Mail.sender") { mutableStateOf(AddrBook.sender(prefs)) }
    var withSender by keep("Mail.withSender") { mutableStateOf(prefs.bool("envSender", true)) }
    var rcpt by keep("Mail.rcpt") { mutableStateOf<List<Addr>>(emptyList()) }
    var skip by keep("Mail.skip") { mutableIntStateOf(0) }
    var repeat by keep("Mail.repeat") { mutableIntStateOf(1) }
    var border by keep("Mail.border") { mutableStateOf(false) }
    var edit by keep("Mail.edit") { mutableStateOf<String?>(null) }    // "new", "sender"
    var pick by keep("Mail.pick") { mutableStateOf(false) }
    var busy by keep("Mail.busy") { mutableStateOf(false) }
    var msg by keep("Mail.msg") { mutableStateOf("") }

    val csv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        scope.launch {
            msg = try {
                val l = withContext(Dispatchers.IO) {
                    val raw = ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: ByteArray(0)
                    // UTF-8, sinon Windows-1252 (export Excel).
                    val t = String(raw, Charsets.UTF_8).let { if ('�' in it) String(raw, charset("windows-1252")) else it }
                    Csv.parse(t)
                }
                rcpt = rcpt + l
                "${l.size} adresse(s) importée(s)."
            } catch (e: Exception) { "Import : ${e.message}" }
        }
    }

    suspend fun build(): File = withContext(Dispatchers.IO) {
        if (labels) Courrier.labels(ctx, sheet, rcpt, skip, repeat, border)
        else Courrier.envelopes(ctx, env, sender.takeIf { withSender }, rcpt)
    }

    ActionScreen(m, bottom = {
        StatusMsg(msg, busy)
        BigButton(
            if (rcpt.isEmpty()) "Ajoutez un destinataire" else if (labels) "Imprimer les étiquettes" else "Imprimer ${rcpt.size} enveloppe(s)",
            Icons.Filled.Print, Brand.Docs, enabled = rcpt.isNotEmpty(), busy = busy,
        ) {
            scope.launch { busy = true; val f = runCatching { build() }; busy = false; f.onSuccess { onPrint(Uri.fromFile(it)) }.onFailure { msg = "Échec : ${it.message}" } }
        }
        if (rcpt.isNotEmpty()) OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch { runCatching { Gen.sharePdf(ctx, build()) }.onFailure { msg = "Échec : ${it.message}" } }
        }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Partager le PDF") }
    }) {
        Hero("Enveloppes et étiquettes", if (labels) sheet.label else env.label, Icons.Filled.Mail, Brand.Docs)
        Segmented(listOf(false, true), labels, { if (it) "Étiquettes" else "Enveloppes" }) { labels = it }

        Section("Destinataires", Icons.Filled.Contacts, sub = if (rcpt.isEmpty()) "Carnet, saisie ou fichier CSV" else "${rcpt.size} adresse(s)") {
            rcpt.forEachIndexed { i, a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontWeight = FontWeight.SemiBold)
                        Text(a.lines().drop(1).joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    IconButton(onClick = { rcpt = rcpt.filterIndexed { k, _ -> k != i } }) { Icon(Icons.Filled.Close, "Retirer") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { edit = "new" }, modifier = Modifier.weight(1f)) { Text("Saisir") }
                OutlinedButton(onClick = { pick = true }, enabled = book.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Carnet (${book.size})") }
            }
            OutlinedButton(onClick = { csv.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.UploadFile, null); Spacer(Modifier.width(6.dp)); Text("Publipostage : importer un CSV")
            }
            Hint("CSV avec en-tête (nom, prénom, adresse, cp, ville, pays) ou colonnes dans cet ordre. Excel : « Enregistrer sous CSV ».")
            if (rcpt.isNotEmpty()) TextButton(onClick = { rcpt = emptyList() }) { Text("Tout retirer") }
        }

        if (!labels) {
            Section("Enveloppe", Icons.Filled.Mail) {
                Chips(Courrier.Env.entries, env, { it.label }) { env = it }
                Switcher("Expéditeur en haut à gauche", withSender, sender.lines().firstOrNull() ?: "Non renseigné") {
                    withSender = it; prefs.setBool("envSender", it)
                }
                OutlinedButton(onClick = { edit = "sender" }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Person, null); Spacer(Modifier.width(6.dp)); Text("Modifier l'expéditeur")
                }
                Hint("Bac arrière, rabat à gauche, face à imprimer vers vous. Choisissez le format d'enveloppe dans « Papier ».")
            }
        } else {
            Section("Planche d'étiquettes", Icons.Filled.Contacts) {
                Chips(Courrier.Sheet.entries, sheet, { it.label }) { sheet = it; skip = skip.coerceAtMost(it.count - 1); repeat = repeat.coerceAtMost(it.count) }
                Counter("Étiquettes déjà utilisées", skip, 0 until sheet.count) { skip = it }
                Counter("Exemplaires par adresse", repeat, 1..sheet.count) { repeat = it }
                Switcher("Cadres gris (essai sur papier ordinaire)", border) { border = it }
                Hint("Imprimez d'abord sur papier ordinaire, superposez à la planche à contre-jour, puis lancez. Taille réelle, sans ajustement.")
            }
        }
    }

    when (edit) {
        "new" -> AddrDialog(Addr(), "Nouvelle adresse", true, { a, keep ->
            rcpt = rcpt + a
            if (keep) { book = (book + a).distinct().sortedBy { it.name.lowercase() }; AddrBook.save(prefs, book) }
            edit = null
        }) { edit = null }
        "sender" -> AddrDialog(sender, "Expéditeur", false, { a, _ -> sender = a; AddrBook.setSender(prefs, a); edit = null }) { edit = null }
    }

    if (pick) AlertDialog(
        onDismissRequest = { pick = false },
        title = { Text("Carnet d'adresses") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                book.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { rcpt = rcpt + a }, modifier = Modifier.weight(1f)) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(a.name, fontWeight = FontWeight.SemiBold)
                                Text(a.lines().drop(1).joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                        }
                        IconButton(onClick = { book = book - a; AddrBook.save(prefs, book) }) { Icon(Icons.Filled.Delete, "Supprimer") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { pick = false }) { Text("Fermer") } },
        dismissButton = {
            TextButton(onClick = { rcpt = rcpt + book; pick = false }) { Text("Tous") }
        },
    )
}
