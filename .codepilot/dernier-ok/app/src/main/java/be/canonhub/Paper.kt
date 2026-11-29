package be.canonhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.ViewHeadline
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** PDF vectoriel dessiné en millimètres. */
object Gen {
    const val MM = 72f / 25.4f

    fun pdf(ctx: Context, name: String, wMm: Float, hMm: Float, pages: Int, draw: (Canvas, Int) -> Unit): File {
        val doc = PdfDocument()
        val w = (wMm * MM).toInt(); val h = (hMm * MM).toInt()
        for (i in 0 until pages) {
            val p = doc.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
            p.canvas.save(); p.canvas.scale(MM, MM); draw(p.canvas, i); p.canvas.restore()
            doc.finishPage(p)
        }
        val f = File(ctx.cacheDir, "$name-${System.currentTimeMillis()}.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f
    }

    /** Aperçu bitmap d'une page (largeur [px]). */
    fun preview(wMm: Float, hMm: Float, px: Int, draw: (Canvas) -> Unit): Bitmap {
        val k = px / wMm
        val b = Bitmap.createBitmap(px, (hMm * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.WHITE)
        c.scale(k, k)
        draw(c)
        return b
    }

    fun sharePdf(ctx: Context, f: File) =
        share(ctx, androidx.core.content.FileProvider.getUriForFile(ctx, "be.canonhub.files", f), "application/pdf")
}

/** Papeterie A4 : lignes, carreaux, points, partitions, listes, planning. */
object Stationery {
    enum class Kind(val label: String, val sub: String) {
        Lined("Ligné", "Lignes simples"),
        Seyes("Seyès", "Grands carreaux 8 mm"),
        Grid("Quadrillé", "Petits carreaux"),
        Dots("Points", "Bullet journal"),
        Mm("Millimétré", "1, 5 et 10 mm"),
        Music("Partition", "10 portées"),
        Todo("Liste", "Cases à cocher"),
        Week("Semaine", "Planning 7 jours"),
    }

    enum class Ink(val label: String, val rgb: Int) {
        Gray("Gris", Color.rgb(170, 170, 170)), Blue("Bleu", Color.rgb(120, 160, 220)),
        Green("Vert", Color.rgb(120, 190, 150)), Black("Noir", Color.rgb(60, 60, 60)),
    }

    data class Opts(
        val kind: Kind = Kind.Lined, val step: Float = 8f, val ink: Ink = Ink.Gray,
        val margin: Boolean = true, val title: String = "", val pages: Int = 1,
    )

    const val W = 210f
    const val H = 297f
    private const val M = 8f   // marge non imprimable confortable

    fun draw(c: Canvas, o: Opts) {
        val thin = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = o.ink.rgb; strokeWidth = 0.15f; style = Paint.Style.STROKE }
        val bold = Paint(thin).apply { strokeWidth = 0.35f }
        val red = Paint(thin).apply { color = Color.rgb(230, 120, 120); strokeWidth = 0.3f }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(80, 80, 80); textSize = 4f }
        var top = M
        if (o.title.isNotBlank()) {
            text.textSize = 5f
            c.drawText(o.title, M + 2f, M + 6f, text)
            top = M + 10f
        }
        val l = M; val r = W - M; val b = H - M
        when (o.kind) {
            Kind.Lined -> {
                var y = top + o.step
                while (y <= b) { c.drawLine(l, y, r, y, thin); y += o.step }
            }
            Kind.Seyes -> {
                var y = top + 8f; var k = 0
                while (y <= b) {
                    c.drawLine(l, y, r, y, if (k % 4 == 0) bold else thin)
                    y += 2f; k++
                }
                var x = l
                while (x <= r) { c.drawLine(x, top + 8f, x, b, thin); x += 8f }
            }
            Kind.Grid -> grid(c, l, top, r, b, o.step, thin)
            Kind.Dots -> {
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = o.ink.rgb; style = Paint.Style.FILL }
                var y = top
                while (y <= b) {
                    var x = l
                    while (x <= r) { c.drawCircle(x, y, 0.3f, dot); x += o.step }
                    y += o.step
                }
            }
            Kind.Mm -> {
                val mid = Paint(thin).apply { strokeWidth = 0.25f }
                val big = Paint(thin).apply { strokeWidth = 0.4f }
                val x0 = l; val y0 = top
                val nx = ((r - x0) / 10f).toInt() * 10; val ny = ((b - y0) / 10f).toInt() * 10
                for (i in 0..nx) { val p = if (i % 10 == 0) big else if (i % 5 == 0) mid else thin; c.drawLine(x0 + i, y0, x0 + i, y0 + ny, p) }
                for (i in 0..ny) { val p = if (i % 10 == 0) big else if (i % 5 == 0) mid else thin; c.drawLine(x0, y0 + i, x0 + nx, y0 + i, p) }
            }
            Kind.Music -> {
                val gap = (b - top) / 10f
                for (s in 0 until 10) {
                    val y0 = top + s * gap + gap / 2 - 4f
                    for (k in 0 until 5) c.drawLine(l + 4f, y0 + k * 2f, r - 4f, y0 + k * 2f, bold)
                }
            }
            Kind.Todo -> {
                var y = top + o.step
                while (y + 1f <= b) {
                    c.drawRect(l + 2f, y - 5f, l + 7f, y, bold)
                    c.drawLine(l + 10f, y, r, y, thin)
                    y += o.step.coerceAtLeast(8f)
                }
            }
            Kind.Week -> {
                val days = listOf("Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche")
                val hh = (b - top) / days.size
                text.textSize = 3.5f
                days.forEachIndexed { i, d ->
                    val y = top + i * hh
                    c.drawRect(l, y, r, y + hh, bold)
                    c.drawText(d, l + 2f, y + 6f, text)
                    var ly = y + 8f + o.step
                    while (ly < y + hh - 1f) { c.drawLine(l + 2f, ly, r - 2f, ly, thin); ly += o.step }
                }
            }
        }
        if (o.margin && o.kind in setOf(Kind.Lined, Kind.Seyes, Kind.Grid)) c.drawLine(l + 25f, top, l + 25f, b, red)
    }

    private fun grid(c: Canvas, l: Float, t: Float, r: Float, b: Float, s: Float, p: Paint) {
        var x = l
        while (x <= r) { c.drawLine(x, t, x, b, p); x += s }
        var y = t
        while (y <= b) { c.drawLine(l, y, r, y, p); y += s }
    }

    fun pdf(ctx: Context, o: Opts): File = Gen.pdf(ctx, "papeterie", W, H, o.pages) { c, _ -> draw(c, o) }
}

@Composable
fun StationeryScreen(m: Modifier, onPrint: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var o by remember { mutableStateOf(Stationery.Opts()) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val pv by produceState<Bitmap?>(null, o) {
        value = withContext(Dispatchers.Default) { Gen.preview(Stationery.W, Stationery.H, 700) { Stationery.draw(it, o) } }
    }
    fun icon(k: Stationery.Kind) = when (k) {
        Stationery.Kind.Lined -> Icons.Filled.ViewHeadline
        Stationery.Kind.Seyes, Stationery.Kind.Grid -> Icons.Filled.GridOn
        Stationery.Kind.Dots -> Icons.Filled.MoreHoriz
        Stationery.Kind.Mm -> Icons.Filled.Straighten
        Stationery.Kind.Music -> Icons.Filled.LibraryMusic
        Stationery.Kind.Todo -> Icons.Filled.CheckBox
        Stationery.Kind.Week -> Icons.Filled.DateRange
    }
    ActionScreen(m, bottom = {
        StatusMsg(msg, busy)
        BigButton("Imprimer · ${o.pages} page(s)", Icons.Filled.Print, Brand.Docs, busy = busy) {
            scope.launch {
                busy = true
                val f = withContext(Dispatchers.IO) { Stationery.pdf(ctx, o) }
                busy = false
                onPrint(Uri.fromFile(f))
            }
        }
        OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch { Gen.sharePdf(ctx, withContext(Dispatchers.IO) { Stationery.pdf(ctx, o) }) }
        }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Partager le PDF") }
    }) {
        Hero("Papeterie", "${o.kind.label} · A4", Icons.Filled.ViewModule, Brand.Docs)
        Section("Modèle", Icons.Filled.ViewModule) {
            ChoiceGrid(Stationery.Kind.entries, o.kind, 2, { it.label }, { it.sub }, ::icon) {
                o = o.copy(kind = it, step = if (it == Stationery.Kind.Grid || it == Stationery.Kind.Dots) 5f else 8f)
            }
        }
        Section("Réglages") {
            if (o.kind in setOf(Stationery.Kind.Lined, Stationery.Kind.Grid, Stationery.Kind.Dots, Stationery.Kind.Todo, Stationery.Kind.Week)) {
                Chips(listOf(4f, 5f, 6f, 7f, 8f, 10f), o.step, { "${it.toInt()} mm" }) { o = o.copy(step = it) }
            }
            Chips(Stationery.Ink.entries, o.ink, { it.label }) { o = o.copy(ink = it) }
            if (o.kind in setOf(Stationery.Kind.Lined, Stationery.Kind.Seyes, Stationery.Kind.Grid)) {
                Switcher("Marge rouge", o.margin) { o = o.copy(margin = it) }
            }
            OutlinedTextField(o.title, { o = o.copy(title = it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Titre en haut (facultatif)") })
            Counter("Pages", o.pages, 1..50) { o = o.copy(pages = it) }
        }
        pv?.let { b ->
            Image(
                b.asImageBitmap(), "Aperçu",
                Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}
