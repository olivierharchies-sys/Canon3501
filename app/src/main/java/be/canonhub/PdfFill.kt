package be.canonhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException

/**
 * Remplir un PDF : texte, coches, date, signature manuscrite, tampon, posés d'un toucher.
 * Les pages d'origine sont rendues en image (200 dpi), les ajouts restent vectoriels.
 */
object PdfFill {
    enum class Tool(val label: String) { Text("Texte"), Check("✓"), Cross("✗"), Date("Date"), Sign("Signature"), Stamp("Tampon") }

    /** Position relative à la page (0..1) ; [size] : hauteur relative du texte ; [w] : largeur relative (signature). */
    data class Mark(val page: Int, val x: Float, val y: Float, val tool: Tool, val text: String = "", val size: Float = 0.016f, val w: Float = 0.28f)

    val STAMPS = listOf("PAYÉ", "REÇU", "COPIE", "APPROUVÉ", "URGENT", "ANNULÉ")

    /** Signature : traits normalisés dans un cadre 3:1. */
    fun loadSign(p: PrinterPrefs): List<List<Offset>> = runCatching {
        val a = JSONArray(p.str("signature", "[]"))
        (0 until a.length()).map { i ->
            val s = a.getJSONArray(i)
            (0 until s.length() / 2).map { k -> Offset(s.getDouble(2 * k).toFloat(), s.getDouble(2 * k + 1).toFloat()) }
        }
    }.getOrDefault(emptyList())

    fun saveSign(p: PrinterPrefs, strokes: List<List<Offset>>) = p.setStr("signature", JSONArray().apply {
        strokes.forEach { s -> put(JSONArray().apply { s.forEach { put(it.x.toDouble()); put(it.y.toDouble()) } }) }
    }.toString())

    fun today(): String = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE).format(java.util.Date())

    /** Dessine les ajouts d'une page sur un canevas de [w]×[h] (points PDF ou pixels d'aperçu). */
    fun draw(c: Canvas, w: Float, h: Float, marks: List<Mark>, sign: List<List<Offset>>) {
        val ink = Color.rgb(20, 30, 110)
        for (m in marks) {
            val x = m.x * w; val y = m.y * h; val s = m.size * h
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = s }
            when (m.tool) {
                Tool.Text, Tool.Date -> m.text.split('\n').forEachIndexed { i, l -> c.drawText(l, x, y + i * s * 1.25f, p) }
                Tool.Check -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.14f; p.strokeCap = Paint.Cap.ROUND
                    val path = android.graphics.Path().apply { moveTo(x - s * 0.45f, y); lineTo(x - s * 0.1f, y + s * 0.4f); lineTo(x + s * 0.5f, y - s * 0.45f) }
                    c.drawPath(path, p)
                }
                Tool.Cross -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.14f; p.strokeCap = Paint.Cap.ROUND
                    val d = s * 0.42f
                    c.drawLine(x - d, y - d, x + d, y + d, p); c.drawLine(x - d, y + d, x + d, y - d, p)
                }
                Tool.Sign -> {
                    val bw = m.w * w; val bh = bw / 3f
                    p.style = Paint.Style.STROKE; p.strokeWidth = bw * 0.01f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                    for (st in sign) {
                        if (st.isEmpty()) continue
                        val path = android.graphics.Path()
                        st.forEachIndexed { i, o ->
                            val px = x - bw / 2 + o.x * bw; val py = y - bh / 2 + o.y * bh
                            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        c.drawPath(path, p)
                    }
                }
                Tool.Stamp -> {
                    val red = Color.rgb(200, 30, 40)
                    p.color = red; p.textSize = s * 1.5f; p.isFakeBoldText = true; p.textAlign = Paint.Align.CENTER
                    val tw = p.measureText(m.text); val th = p.textSize
                    c.save(); c.rotate(-12f, x, y)
                    c.drawText(m.text, x, y + th * 0.35f, p)
                    val sub = Paint(p).apply { textSize = th * 0.35f; isFakeBoldText = false }
                    c.drawText(today(), x, y + th * 0.85f, sub)
                    p.style = Paint.Style.STROKE; p.strokeWidth = th * 0.07f
                    c.drawRoundRect(RectF(x - tw / 2 - th * 0.3f, y - th * 0.7f, x + tw / 2 + th * 0.3f, y + th * 1.05f), th * 0.2f, th * 0.2f, p)
                    c.restore()
                }
            }
        }
    }

    /** Page d'aperçu (largeur [px]) avec ses ajouts. */
    fun preview(ctx: Context, uri: Uri, page: Int, px: Int, marks: List<Mark>, sign: List<List<Offset>>): Bitmap? {
        val fd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: return null
        return fd.use {
            PdfRenderer(it).use { r ->
                if (page !in 0 until r.pageCount) return null
                r.openPage(page).use { pg ->
                    val h = (px.toFloat() * pg.height / pg.width).toInt().coerceAtLeast(1)
                    val b = Bitmap.createBitmap(px, h, Bitmap.Config.ARGB_8888)
                    b.eraseColor(Color.WHITE)
                    pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    draw(Canvas(b), px.toFloat(), h.toFloat(), marks.filter { m -> m.page == page }, sign)
                    return b
                }
            }
        }
    }

    fun pageCount(ctx: Context, uri: Uri): Int =
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { fd -> PdfRenderer(fd).use { it.pageCount } } ?: 0

    /** PDF final : chaque page en image 200 dpi + ajouts vectoriels. */
    fun build(ctx: Context, uri: Uri, marks: List<Mark>, sign: List<List<Offset>>): File {
        val fd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("PDF illisible")
        val doc = PdfDocument()
        fd.use {
            PdfRenderer(it).use { r ->
                for (i in 0 until r.pageCount) r.openPage(i).use { pg ->
                    val w = pg.width; val h = pg.height
                    val k = 200f / 72f
                    val b = Bitmap.createBitmap((w * k).toInt(), (h * k).toInt(), Bitmap.Config.ARGB_8888)
                    b.eraseColor(Color.WHITE)
                    pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    val out = doc.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                    out.canvas.drawBitmap(b, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                    draw(out.canvas, w.toFloat(), h.toFloat(), marks.filter { m -> m.page == i }, sign)
                    doc.finishPage(out)
                    b.recycle()
                }
            }
        }
        val f = File(ctx.cacheDir, "rempli-${System.currentTimeMillis()}.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f
    }
}

@Composable
private fun SignPad(onDone: (List<List<Offset>>) -> Unit, onCancel: () -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var cur by remember { mutableStateOf<List<Offset>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Votre signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.foundation.Canvas(
                    Modifier.fillMaxWidth().aspectRatio(3f).background(androidx.compose.ui.graphics.Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { o -> cur = listOf(Offset(o.x / size.width, o.y / size.height)) },
                                onDragEnd = { if (cur.size > 1) strokes.add(cur); cur = emptyList() },
                            ) { ch, _ -> cur = cur + Offset(ch.position.x / size.width, ch.position.y / size.height) }
                        },
                ) {
                    val all = strokes + listOf(cur)
                    for (s in all) {
                        if (s.size < 2) continue
                        val path = androidx.compose.ui.graphics.Path()
                        s.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x * size.width, o.y * size.height) else path.lineTo(o.x * size.width, o.y * size.height) }
                        drawPath(path, androidx.compose.ui.graphics.Color(0xFF141E6E), style = Stroke(width = 4f))
                    }
                }
                Hint("Signez au doigt dans le cadre. Gardée pour les prochaines fois.")
            }
        },
        confirmButton = { TextButton(enabled = strokes.isNotEmpty(), onClick = { onDone(strokes.toList()) }) { Text("OK") } },
        dismissButton = {
            Row {
                TextButton(onClick = { strokes.clear() }) { Text("Effacer") }
                TextButton(onClick = onCancel) { Text("Annuler") }
            }
        },
    )
}

@Composable
fun PdfFillScreen(m: Modifier, onPrint: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = keepScope("PdfFill")
    val prefs = remember { PrinterPrefs(ctx) }
    var uri by keep("PdfFill.uri") { mutableStateOf<Uri?>(null) }
    var count by keep("PdfFill.count") { mutableIntStateOf(0) }
    var page by keep("PdfFill.page") { mutableIntStateOf(0) }
    var tool by keep("PdfFill.tool") { mutableStateOf(PdfFill.Tool.Text) }
    var textSz by keep("PdfFill.textSz") { mutableFloatStateOf(0.016f) }
    var signW by keep("PdfFill.signW") { mutableFloatStateOf(0.28f) }
    var stamp by keep("PdfFill.stamp") { mutableStateOf(PdfFill.STAMPS[0]) }
    val marks = keep("PdfFill.marks") { mutableStateListOf<PdfFill.Mark>() }
    var sign by keep("PdfFill.sign") { mutableStateOf(PdfFill.loadSign(prefs)) }
    var askText by keep("PdfFill.askText") { mutableStateOf<Offset?>(null) }
    var pad by keep("PdfFill.pad") { mutableStateOf(false) }
    var busy by keep("PdfFill.busy") { mutableStateOf(false) }
    var msg by keep("PdfFill.msg") { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u == null) return@rememberLauncherForActivityResult
        uri = u; page = 0; marks.clear(); msg = ""
        scope.launch { count = runCatching { withContext(Dispatchers.IO) { PdfFill.pageCount(ctx, u) } }.getOrDefault(0) }
    }
    val snapshot = marks.toList()
    val pv by produceState<Bitmap?>(null, uri, page, snapshot, sign) {
        val u = uri
        value = if (u == null) null else withContext(Dispatchers.IO) { runCatching { PdfFill.preview(ctx, u, page, 1000, snapshot, sign) }.getOrNull() }
    }

    fun place(o: Offset) {
        when (tool) {
            PdfFill.Tool.Text -> askText = o
            PdfFill.Tool.Date -> marks.add(PdfFill.Mark(page, o.x, o.y, tool, PdfFill.today(), textSz))
            PdfFill.Tool.Sign -> if (sign.isEmpty()) pad = true else marks.add(PdfFill.Mark(page, o.x, o.y, tool, w = signW))
            PdfFill.Tool.Stamp -> marks.add(PdfFill.Mark(page, o.x, o.y, tool, stamp, textSz))
            else -> marks.add(PdfFill.Mark(page, o.x, o.y, tool, size = textSz))
        }
    }

    suspend fun result(): File = withContext(Dispatchers.IO) { PdfFill.build(ctx, uri ?: throw IOException("aucun PDF"), marks.toList(), sign) }
    fun run(label: String, block: suspend (File) -> String) {
        scope.launch {
            busy = true; msg = label
            msg = try { block(result()) } catch (e: Exception) { "Échec : ${e.message}" }
            busy = false
        }
    }

    ActionScreen(m, bottom = {
        StatusMsg(msg, busy)
        if (uri == null) BigButton("Choisir un PDF", Icons.Filled.UploadFile, Brand.Docs) { picker.launch(arrayOf("application/pdf")) }
        else {
            BigButton("Imprimer", Icons.Filled.Print, Brand.Print, busy = busy) {
                scope.launch { busy = true; val f = runCatching { result() }; busy = false; f.onSuccess { onPrint(Uri.fromFile(it)) }.onFailure { msg = "Échec : ${it.message}" } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                    run("Enregistrement…") { f ->
                        Output.save(ctx, OutType.PDF, null, Output.name("Rempli_{date}_{heure}")) { o -> f.inputStream().use { it.copyTo(o) } }
                        "Enregistré dans Documents."
                    }
                }) { Icon(Icons.Filled.Save, null); Spacer(Modifier.width(4.dp)); Text("Enregistrer") }
                OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                    run("Préparation…") { f -> withContext(Dispatchers.Main) { Gen.sharePdf(ctx, f) }; "" }
                }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(4.dp)); Text("Partager") }
            }
        }
    }) {
        Hero("Remplir un PDF", if (uri == null) "Formulaire, contrat, bon de commande" else "Page ${page + 1}/$count · ${marks.size} ajout(s)", Icons.Filled.EditNote, Brand.Docs)
        if (uri != null) {
            Section("Outil", Icons.Filled.Draw, sub = "Touchez la page pour poser") {
                Chips(PdfFill.Tool.entries, tool, { it.label }) { tool = it; if (it == PdfFill.Tool.Sign && sign.isEmpty()) pad = true }
                when (tool) {
                    PdfFill.Tool.Sign -> {
                        Text("Largeur : ${(signW * 100).toInt()} % de la page", style = MaterialTheme.typography.bodySmall)
                        Slider(signW, { signW = it }, valueRange = 0.12f..0.5f)
                        TextButton(onClick = { pad = true }) { Text(if (sign.isEmpty()) "Créer ma signature" else "Refaire ma signature") }
                    }
                    else -> {
                        if (tool == PdfFill.Tool.Stamp) Chips(PdfFill.STAMPS, stamp, { it }) { stamp = it }
                        Text("Taille : ${(textSz * 842).toInt()} pt", style = MaterialTheme.typography.bodySmall)
                        Slider(textSz, { textSz = it }, valueRange = 0.008f..0.04f)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = page > 0, onClick = { page-- }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Page précédente") }
                Text("Page ${page + 1} / $count", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                IconButton(enabled = marks.any { it.page == page }, onClick = {
                    marks.indexOfLast { it.page == page }.takeIf { it >= 0 }?.let { marks.removeAt(it) }
                }) { Icon(Icons.AutoMirrored.Filled.Undo, "Annuler le dernier ajout") }
                IconButton(enabled = page < count - 1, onClick = { page++ }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Page suivante") }
            }
            pv?.let { b ->
                Image(
                    b.asImageBitmap(), "Page",
                    Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        .pointerInput(tool, page) {
                            detectTapGestures { o -> place(Offset(o.x / size.width, o.y / size.height)) }
                        },
                )
            }
            TextButton(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text("Choisir un autre PDF") }
            Hint("Résultat : pages en image 200 dpi (texte d'origine non sélectionnable), ajouts nets.")
        } else Hint("Touchez la page à l'endroit voulu : texte, coche, date, signature ou tampon.")
    }

    askText?.let { o ->
        var t by remember(o) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askText = null },
            title = { Text("Texte") },
            text = { OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), label = { Text("Plusieurs lignes possibles") }) },
            confirmButton = {
                TextButton(enabled = t.isNotBlank(), onClick = { marks.add(PdfFill.Mark(page, o.x, o.y, PdfFill.Tool.Text, t, textSz)); askText = null }) { Text("Poser") }
            },
            dismissButton = { TextButton(onClick = { askText = null }) { Text("Annuler") } },
        )
    }
    if (pad) SignPad({ s -> sign = s; PdfFill.saveSign(prefs, s); pad = false }) { pad = false }
}
