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
import androidx.compose.ui.Alignment
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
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
import androidx.compose.material.icons.automirrored.filled.ViewSidebar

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

/** Papeterie A4 : lignes, carreaux, points, partitions, listes, planning, repères. */
object Stationery {
    enum class Kind(val label: String, val sub: String) {
        Lined("Ligné", "Lignes simples"),
        Seyes("Seyès", "Grands carreaux 8 mm"),
        Grid("Quadrillé", "Petits carreaux"),
        Dots("Points", "Bullet journal"),
        Mm("Millimétré", "1, 5 et 10 mm"),
        Iso("Isométrique", "Points en triangles"),
        Hex("Hexagonal", "Alvéoles"),
        Writing("Écriture", "Lignes et pointillé"),
        Cornell("Cornell", "Prise de notes"),
        Calli("Calligraphie", "Lignes et pente 55°"),
        Polar("Polaire", "Cercles et angles"),
        Log("Semi-log", "3 décades"),
        Music("Partition", "10 portées"),
        Tab("Tablature", "Guitare, 6 cordes"),
        Todo("Liste", "Cases à cocher"),
        Week("Semaine", "Planning 7 jours"),
        Mark("Repère seul", "Sur feuilles déjà imprimées"),
    }

    enum class Ink(val label: String, val rgb: Int, val color: Boolean) {
        Gray("Gris", Color.rgb(170, 170, 170), false), Blue("Bleu", Color.rgb(120, 160, 220), true),
        Green("Vert", Color.rgb(120, 190, 150), true), Black("Noir", Color.rgb(60, 60, 60), false),
    }

    data class Opts(
        val kind: Kind = Kind.Lined, val step: Float = 8f, val ink: Ink = Ink.Gray,
        val margin: Boolean = true, val title: String = "", val pages: Int = 1,
        /** Repères de perforatrice au bord de la feuille. */
        val punch: Punch = Punch.None,
        /** Recto-verso : repère à droite sur les pages paires. */
        val punchBack: Boolean = false,
        /** Bac entier : [TRAY] pages, arrêt automatique quand l'imprimante signale « plus de papier ». */
        val untilEmpty: Boolean = false,
        /** Numéro en bas de page : premier numéro, incrément 1 ou 2. */
        val num: Boolean = false, val numStart: Int = 1, val numStep: Int = 1,
        /** Numéro au coin extérieur (droite au recto, gauche au verso) au lieu du centre. */
        val numOuter: Boolean = false,
        /** Marge de reliure (mm) côté repère. */
        val binding: Float = 0f,
        /** Recto-verso manuel : impaires, retournement guidé, puis paires. */
        val duplexManual: Boolean = false,
        /** Épaisseur des traits (× réglage d'origine). */
        val weight: Float = 1f,
    ) {
        val count get() = if (untilEmpty && !duplexManual) TRAY else pages
        /** Pages paires = versos (repère, reliure et numéro côté droit/gauche inversés). */
        val back get() = punchBack || duplexManual
        /** Repères effectifs : « Repère seul » en impose au moins un. */
        val marks get() = if (kind == Kind.Mark && punch == Punch.None) Punch.Mid else punch

        fun save(): String = org.json.JSONObject().put("k", kind.name).put("s", step.toDouble()).put("i", ink.name)
            .put("m", margin).put("t", title).put("p", pages).put("pu", punch.name).put("pb", punchBack).put("u", untilEmpty)
            .put("n", num).put("ns", numStart).put("nst", numStep).put("no", numOuter)
            .put("bi", binding.toDouble()).put("dm", duplexManual).put("w", weight.toDouble()).toString()

        companion object {
            fun load(s: String?): Opts = runCatching {
                val o = org.json.JSONObject(s ?: return Opts())
                Opts(
                    Kind.valueOf(o.optString("k", "Lined")), o.optDouble("s", 8.0).toFloat(), Ink.valueOf(o.optString("i", "Gray")),
                    o.optBoolean("m", true), o.optString("t"), o.optInt("p", 1).coerceIn(1, 50),
                    Punch.of(o.optString("pu")), o.optBoolean("pb"), o.optBoolean("u"),
                    o.optBoolean("n"), o.optInt("ns", 1).coerceIn(1, 999), if (o.optInt("nst", 1) == 2) 2 else 1,
                    o.optBoolean("no"), o.optDouble("bi", 0.0).toFloat(), o.optBoolean("dm"),
                    o.optDouble("w", 1.0).toFloat().takeIf { it in Stationery.WEIGHTS } ?: 1f,
                )
            }.getOrDefault(Opts())
        }
    }

    /** Épaisseurs proposées (1 = réglage d'origine). */
    val WEIGHTS = listOf(0.7f, 1f, 1.5f, 2f)

    /** Capacité du bac arrière de la G3501 (papier ordinaire). */
    const val TRAY = 100
    const val W = 210f
    const val H = 297f
    private const val M = 8f   // marge non imprimable confortable

    /** Dessine la page [page] (0 = première). */
    fun draw(c: Canvas, o: Opts, page: Int = 0) {
        val verso = Punch.right(o.back, page + 1)
        o.marks.draw(c, W, H, verso)
        if (o.num) {
            val np = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(110, 110, 110); textSize = 3.5f }
            val x = when {
                !o.numOuter -> { np.textAlign = Paint.Align.CENTER; W / 2 }
                verso -> { np.textAlign = Paint.Align.LEFT; M + 2f }
                else -> { np.textAlign = Paint.Align.RIGHT; W - M - 2f }
            }
            c.drawText("${o.numStart + page * o.numStep}", x, H - M - 1f, np)
        }
        if (o.kind == Kind.Mark) return
        val wk = o.weight
        val thin = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = o.ink.rgb; strokeWidth = 0.15f * wk; style = Paint.Style.STROKE }
        val bold = Paint(thin).apply { strokeWidth = 0.35f * wk }
        val red = Paint(thin).apply { color = Color.rgb(230, 120, 120); strokeWidth = 0.3f * wk }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(80, 80, 80); textSize = 4f }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = o.ink.rgb; style = Paint.Style.FILL }
        var top = M
        if (o.title.isNotBlank()) {
            text.textSize = 5f
            c.drawText(o.title, M + 2f + if (!verso) o.binding else 0f, M + 6f, text)
            top = M + 10f
        }
        // Numéro en bas : contenu raccourci pour lui laisser la place.
        // Reliure : contenu décalé du côté du repère (gauche au recto, droite au verso).
        val l = M + if (!verso) o.binding else 0f
        val r = W - M - if (verso) o.binding else 0f
        val b = H - M - if (o.num) 6f else 0f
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
                var y = top
                while (y <= b) {
                    var x = l
                    while (x <= r) { c.drawCircle(x, y, 0.3f * wk, dot); x += o.step }
                    y += o.step
                }
            }
            Kind.Mm -> {
                val mid = Paint(thin).apply { strokeWidth = 0.25f * wk }
                val big = Paint(thin).apply { strokeWidth = 0.4f * wk }
                val x0 = l; val y0 = top
                val nx = ((r - x0) / 10f).toInt() * 10; val ny = ((b - y0) / 10f).toInt() * 10
                for (i in 0..nx) { val p = if (i % 10 == 0) big else if (i % 5 == 0) mid else thin; c.drawLine(x0 + i, y0, x0 + i, y0 + ny, p) }
                for (i in 0..ny) { val p = if (i % 10 == 0) big else if (i % 5 == 0) mid else thin; c.drawLine(x0, y0 + i, x0 + nx, y0 + i, p) }
            }
            Kind.Iso -> {
                // Réseau triangulaire : rangées espacées de step·√3/2, décalées d'un demi-pas.
                val dy = o.step * 0.8660254f
                var y = top; var row = 0
                while (y <= b) {
                    var x = l + if (row % 2 == 1) o.step / 2 else 0f
                    while (x <= r) { c.drawCircle(x, y, 0.3f * wk, dot); x += o.step }
                    y += dy; row++
                }
            }
            Kind.Hex -> {
                // Hexagones à sommet en haut, côté = step.
                val s = o.step; val hw = s * 0.8660254f
                val path = android.graphics.Path()
                var cy = top + s; var row = 0
                while (cy + s <= b) {
                    var cx = l + hw + if (row % 2 == 1) hw else 0f
                    while (cx + hw <= r) {
                        path.moveTo(cx, cy - s)
                        path.lineTo(cx + hw, cy - s / 2); path.lineTo(cx + hw, cy + s / 2)
                        path.lineTo(cx, cy + s); path.lineTo(cx - hw, cy + s / 2); path.lineTo(cx - hw, cy - s / 2)
                        path.close()
                        cx += 2 * hw
                    }
                    cy += 1.5f * s; row++
                }
                c.drawPath(path, thin)
            }
            Kind.Writing -> {
                // Par ligne : haut des lettres (fin), milieu en pointillé, ligne d'écriture (épaisse).
                val dash = Paint(thin).apply { pathEffect = android.graphics.DashPathEffect(floatArrayOf(1f, 1f), 0f) }
                val x = o.step / 2
                var base = top + 3 * x
                while (base <= b) {
                    c.drawLine(l, base - 2 * x, r, base - 2 * x, thin)
                    c.drawLine(l, base - x, r, base - x, dash)
                    c.drawLine(l, base, r, base, bold)
                    base += 3.5f * x
                }
            }
            Kind.Cornell -> {
                // Colonne des mots-clés (60 mm), notes à droite, résumé en bas (50 mm).
                val sum = b - 50f
                c.drawLine(l + 60f, top, l + 60f, sum, bold)
                c.drawLine(l, sum, r, sum, bold)
                var y = top + o.step
                while (y < sum) { c.drawLine(l + 62f, y, r, y, thin); y += o.step }
                y = sum + o.step
                while (y <= b) { c.drawLine(l, y, r, y, thin); y += o.step }
                text.textSize = 3f
                c.drawText("Mots-clés", l + 1f, top + 4f, text)
                c.drawText("Résumé", l + 1f, sum + 4f, text)
            }
            Kind.Calli -> {
                // Lignes d'écriture (hampes, corps, ligne de base, jambages) et pentes à 55°.
                val x = o.step
                val dash = Paint(thin).apply { pathEffect = android.graphics.DashPathEffect(floatArrayOf(1f, 1f), 0f) }
                var base = top + 3 * x
                while (base + x <= b) {
                    c.drawLine(l, base - 2 * x, r, base - 2 * x, thin)
                    c.drawLine(l, base - x, r, base - x, dash)
                    c.drawLine(l, base, r, base, bold)
                    c.drawLine(l, base + x, r, base + x, thin)
                    base += 5 * x
                }
                val dx = (b - top) / kotlin.math.tan(Math.toRadians(55.0)).toFloat()
                c.save(); c.clipRect(l, top, r, b)
                var sx = l - dx
                while (sx <= r) { c.drawLine(sx, b, sx + dx, top, thin); sx += 10f }
                c.restore()
            }
            Kind.Polar -> {
                val cx = (l + r) / 2; val cy = (top + b) / 2
                val rad = minOf(r - l, b - top) / 2
                var k = 1
                while (k * o.step <= rad) { c.drawCircle(cx, cy, k * o.step, if (k % 5 == 0) bold else thin); k++ }
                for (a in 0 until 360 step 15) {
                    val t = Math.toRadians(a.toDouble())
                    c.drawLine(cx, cy, cx + rad * kotlin.math.cos(t).toFloat(), cy - rad * kotlin.math.sin(t).toFloat(), if (a % 90 == 0) bold else thin)
                }
                text.textSize = 2.5f
                for (a in 0 until 360 step 30) {
                    val t = Math.toRadians(a.toDouble())
                    c.drawText("$a°", cx + (rad + 1f) * kotlin.math.cos(t).toFloat() - 2f, cy - (rad + 1f) * kotlin.math.sin(t).toFloat() + 1f, text)
                }
            }
            Kind.Log -> {
                // Abscisses linéaires (5 et 10 mm), ordonnées logarithmiques sur 3 décades.
                val dec = (b - top) / 3f
                var x = l; var i = 0
                while (x <= r) { c.drawLine(x, top, x, b, if (i % 2 == 0) bold else thin); x += 5f; i++ }
                for (d in 0 until 3) for (k in 1..9) {
                    val y = b - (d + kotlin.math.log10(k.toFloat())) * dec
                    c.drawLine(l, y, r, y, if (k == 1) bold else thin)
                }
                c.drawLine(l, top, r, top, bold)
            }
            Kind.Tab -> {
                // Portées de 6 cordes, interligne 3 mm.
                val h = 15f; val gap = 12f
                text.textSize = 3.5f
                var y0 = top + 6f
                while (y0 + h <= b) {
                    for (k in 0 until 6) c.drawLine(l + 4f, y0 + k * 3f, r - 4f, y0 + k * 3f, thin)
                    c.drawLine(l + 4f, y0, l + 4f, y0 + h, bold)
                    c.drawText("T", l + 6f, y0 + 4f, text); c.drawText("A", l + 6f, y0 + 9f, text); c.drawText("B", l + 6f, y0 + 14f, text)
                    y0 += h + gap
                }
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
            Kind.Mark -> {}
        }
        if (o.margin && o.kind in setOf(Kind.Lined, Kind.Seyes, Kind.Grid)) c.drawLine(l + 25f, top, l + 25f, b, red)
    }

    private fun grid(c: Canvas, l: Float, t: Float, r: Float, b: Float, s: Float, p: Paint) {
        var x = l
        while (x <= r) { c.drawLine(x, t, x, b, p); x += s }
        var y = t
        while (y <= b) { c.drawLine(l, y, r, y, p); y += s }
    }

    fun pdf(ctx: Context, o: Opts): File = Gen.pdf(ctx, "papeterie", W, H, o.count) { c, i -> draw(c, o, i) }

    /** Modèles où le pas est réglable, et leur pas par défaut. */
    val STEP = setOf(Kind.Lined, Kind.Grid, Kind.Dots, Kind.Iso, Kind.Hex, Kind.Writing, Kind.Cornell, Kind.Calli, Kind.Polar, Kind.Todo, Kind.Week)
    fun defaultStep(k: Kind) = when (k) { Kind.Grid, Kind.Dots, Kind.Iso, Kind.Writing, Kind.Calli -> 5f; Kind.Polar -> 10f; else -> 8f }

    // ----- Préréglages nommés -----
    private fun sp(ctx: Context) = ctx.getSharedPreferences("stationery", Context.MODE_PRIVATE)
    fun presets(ctx: Context): List<Pair<String, Opts>> = runCatching {
        val a = org.json.JSONArray(sp(ctx).getString("presets", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("name") to Opts.load(o.getString("opts")) } }
    }.getOrDefault(emptyList())
    fun savePresets(ctx: Context, l: List<Pair<String, Opts>>) {
        val a = org.json.JSONArray()
        l.forEach { (n, o) -> a.put(org.json.JSONObject().put("name", n).put("opts", o.save())) }
        sp(ctx).edit().putString("presets", a.toString()).apply()
    }
}

@Composable
fun StationeryScreen(m: Modifier, prefs: PrinterPrefs, ip: String, onPrint: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sp = remember { ctx.getSharedPreferences("stationery", Context.MODE_PRIVATE) }
    var o by remember { mutableStateOf(Stationery.Opts.load(sp.getString("last", null))) }
    LaunchedEffect(o) { sp.edit().putString("last", o.save()).apply() }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var pvPage by remember { mutableStateOf(0) }
    var presets by remember { mutableStateOf(Stationery.presets(ctx)) }
    var presetName by remember { mutableStateOf("") }
    /** Recto-verso manuel : PDF dont les versos restent à imprimer. */
    var versos by remember { mutableStateOf<File?>(null) }
    val drv = rememberDriver(prefs, true)
    val direct = Gutenprint.available && ip.isNotBlank()
    val page = pvPage.coerceAtMost(o.count - 1).coerceAtLeast(0)
    val pv by produceState<Bitmap?>(null, o, page) {
        value = withContext(Dispatchers.Default) { Gen.preview(Stationery.W, Stationery.H, 700) { Stationery.draw(it, o, page) } }
    }
    fun icon(k: Stationery.Kind) = when (k) {
        Stationery.Kind.Lined -> Icons.Filled.ViewHeadline
        Stationery.Kind.Seyes, Stationery.Kind.Grid -> Icons.Filled.GridOn
        Stationery.Kind.Dots -> Icons.Filled.MoreHoriz
        Stationery.Kind.Mm, Stationery.Kind.Log -> Icons.Filled.Straighten
        Stationery.Kind.Iso -> Icons.Filled.ChangeHistory
        Stationery.Kind.Hex -> Icons.Filled.GridView
        Stationery.Kind.Writing, Stationery.Kind.Calli -> Icons.Filled.Create
        Stationery.Kind.Cornell -> Icons.AutoMirrored.Filled.ViewSidebar
        Stationery.Kind.Polar -> Icons.Filled.TrackChanges
        Stationery.Kind.Music, Stationery.Kind.Tab -> Icons.Filled.LibraryMusic
        Stationery.Kind.Todo -> Icons.Filled.CheckBox
        Stationery.Kind.Week -> Icons.Filled.DateRange
        Stationery.Kind.Mark -> Icons.Filled.Remove
    }

    /** Pilote intégré, taille réelle (100 %) ; [pages] : plage (vide = toutes). */
    suspend fun send(f: File, pages: String = ""): String {
        val base = drv.selFor(o.ink.color)
        val sel = if (drv.choices["PageSize"]?.any { it.name == "A4" } == true) base + ("PageSize" to "A4") else base
        val r = Gutenprint.print(
            ctx, ip, Uri.fromFile(f), "application/pdf", sel, borderless = false, fill = false, dpi = 300, truePage = true,
            job = Gutenprint.Job(pages = pages, orient = Orient.Portrait, stopWhenEmpty = o.untilEmpty && !o.duplexManual),
        ) { t -> msg = t }
        markPrint(ctx)
        return r
    }
    fun launchPrint(block: suspend () -> Unit) = scope.launch {
        busy = true
        try { block() } catch (e: Exception) { msg = "Échec : ${e.message ?: e.javaClass.simpleName}" }
        busy = false
    }

    versos?.let { f ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Retournez la pile") },
            text = {
                Text(
                    "Les rectos sont imprimés. Reprenez les feuilles sans changer leur ordre, " +
                        "face imprimée vers l'arrière, haut de page en premier, puis remettez-les dans le bac." +
                        if (o.count % 2 == 1) "\nNombre de pages impair : la dernière feuille garde un verso blanc." else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    versos = null
                    launchPrint { msg = send(f, (2..o.count step 2).joinToString(",")) }
                }) { Text("Imprimer les versos") }
            },
            dismissButton = { TextButton(onClick = { versos = null; msg = "Versos annulés." }) { Text("Annuler") } },
        )
    }

    ActionScreen(m, bottom = {
        StatusMsg(msg, busy)
        BigButton(
            when {
                o.duplexManual -> "Imprimer recto-verso · ${o.pages} page(s)"
                o.untilEmpty -> "Imprimer jusqu'au bac vide"
                else -> "Imprimer · ${o.pages} page(s)"
            },
            Icons.Filled.Print, Brand.Docs, busy = busy,
        ) {
            launchPrint {
                msg = "Préparation…"
                val f = withContext(Dispatchers.IO) { Stationery.pdf(ctx, o) }
                when {
                    !direct -> { msg = ""; onPrint(Uri.fromFile(f)) }
                    o.duplexManual && o.count > 1 -> { msg = send(f, (1..o.count step 2).joinToString(",")); versos = f }
                    else -> msg = send(f)
                }
            }
        }
        if (direct) OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch { onPrint(Uri.fromFile(withContext(Dispatchers.IO) { Stationery.pdf(ctx, o) })) }
        }) { Icon(Icons.Filled.Tune, null); Spacer(Modifier.width(6.dp)); Text("Autres options d'impression") }
        OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch { Gen.sharePdf(ctx, withContext(Dispatchers.IO) { Stationery.pdf(ctx, o) }) }
        }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Partager le PDF") }
    }) {
        Hero("Papeterie", "${o.kind.label} · A4" + if (direct) " · taille réelle" else "", Icons.Filled.ViewModule, Brand.Docs)
        if (presets.isNotEmpty()) Section("Préréglages", Icons.Filled.Bookmark) {
            presets.forEachIndexed { i, (n, po) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(modifier = Modifier.weight(1f), onClick = { o = po; msg = "Préréglage « $n » appliqué." }) { Text(n, Modifier.fillMaxWidth()) }
                    IconButton(onClick = {
                        presets = presets.filterIndexed { k, _ -> k != i }; Stationery.savePresets(ctx, presets)
                    }) { Icon(Icons.Filled.Close, "Supprimer") }
                }
            }
        }
        Section("Modèle", Icons.Filled.ViewModule) {
            ChoiceGrid(Stationery.Kind.entries, o.kind, 2, { it.label }, { it.sub }, ::icon) {
                o = o.copy(kind = it, step = Stationery.defaultStep(it))
            }
        }
        Section("Réglages") {
            if (o.kind in Stationery.STEP) {
                Chips(listOf(4f, 5f, 6f, 7f, 8f, 10f), o.step, { "${it.toInt()} mm" }) { o = o.copy(step = it) }
            }
            if (o.kind != Stationery.Kind.Mark) {
                Chips(Stationery.Ink.entries, o.ink, { it.label }) { o = o.copy(ink = it) }
                Label("Épaisseur des traits")
                Chips(Stationery.WEIGHTS, o.weight, { when (it) { 0.7f -> "Fin"; 1f -> "Normal"; 1.5f -> "Marqué"; else -> "Fort" } }) { o = o.copy(weight = it) }
            }
            if (o.kind in setOf(Stationery.Kind.Lined, Stationery.Kind.Seyes, Stationery.Kind.Grid)) {
                Switcher("Marge rouge", o.margin) { o = o.copy(margin = it) }
            }
            if (o.kind != Stationery.Kind.Mark) {
                OutlinedTextField(o.title, { o = o.copy(title = it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Titre en haut (facultatif)") })
                Label("Marge de reliure")
                Chips(listOf(0f, 5f, 10f), o.binding, { if (it == 0f) "Aucune" else "${it.toInt()} mm" }) { o = o.copy(binding = it) }
            }
        }
        Section("Repère perforatrice", Icons.Filled.Remove) {
            val choices = if (o.kind == Stationery.Kind.Mark) Punch.entries - Punch.None else Punch.entries
            Chips(choices, o.marks, { it.label }) { o = o.copy(punch = it) }
            if (o.marks != Punch.None && !o.duplexManual) Switcher("Recto-verso", o.punchBack, "Repère à droite sur les pages paires") { o = o.copy(punchBack = it) }
            if (o.kind == Stationery.Kind.Mark) Hint("Placez les feuilles imprimées comme des feuilles neuves : face à marquer visible, haut de page en premier.")
        }
        Section("Numérotation") {
            Switcher("Numéroter les pages", o.num, if (o.numOuter) "En bas, coin extérieur" else "En bas, au centre") { o = o.copy(num = it) }
            if (o.num) {
                Counter("Premier numéro", o.numStart, 1..999) { o = o.copy(numStart = it) }
                Chips(listOf(1, 2), o.numStep, { "+$it" }) { o = o.copy(numStep = it) }
                Switcher("Coin extérieur", o.numOuter, "Droite au recto, gauche au verso") { o = o.copy(numOuter = it) }
            }
        }
        Section("Quantité") {
            Switcher("Recto-verso manuel", o.duplexManual, "Rectos, puis retournement guidé, puis versos") {
                o = o.copy(duplexManual = it, untilEmpty = if (it) false else o.untilEmpty)
            }
            if (!o.duplexManual) Switcher(
                "Jusqu'au bac vide", o.untilEmpty,
                if (direct) "Arrêt automatique quand l'imprimante n'a plus de papier"
                else "${Stationery.TRAY} pages : appuyez sur Stop quand le bac est vide",
            ) { o = o.copy(untilEmpty = it) }
            if (!o.untilEmpty || o.duplexManual) Counter("Pages", o.pages, 1..50) { o = o.copy(pages = it) }
            if (o.duplexManual && !direct) Hint("Recto-verso guidé disponible avec le pilote intégré seulement.")
            TrayRow()
        }
        Section("Enregistrer", Icons.Filled.Bookmark) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(presetName, { presetName = it }, Modifier.weight(1f), singleLine = true, label = { Text("Nom du préréglage") })
                Button(enabled = presetName.isNotBlank(), onClick = {
                    presets = presets.filter { it.first != presetName.trim() } + (presetName.trim() to o)
                    Stationery.savePresets(ctx, presets); msg = "Préréglage « ${presetName.trim()} » enregistré."; presetName = ""
                }) { Text("OK") }
            }
        }
        if (o.count > 1) Chips(listOf(0, 1), pvPage.coerceAtMost(1), { if (it == 0) "Aperçu recto" else "Aperçu verso" }) { pvPage = it }
        pv?.let { b ->
            Image(
                b.asImageBitmap(), "Aperçu",
                Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}
