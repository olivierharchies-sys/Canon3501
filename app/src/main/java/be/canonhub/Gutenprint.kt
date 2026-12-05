package be.canonhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Pilote d'impression intégré : Gutenprint (logiciel libre, GPL v2+), modèle « Canon G3000 series ».
 * Produit le flux Canon avec type de papier, qualité et sans bordure, puis l'envoie en BJNP (port 8611).
 * EXPÉRIMENTAL : la G3000 est marquée expérimentale dans Gutenprint.
 */
object Gutenprint {
    private val DRIVERS = listOf("bjc-PIXMA-G3000", "bjc-G3000-series")

    /** Paramètres proposés à l'écran, dans l'ordre. */
    val PARAMS = listOf(
        "PageSize" to "Format", "MediaType" to "Type de papier", "Resolution" to "Qualité",
        "InputSlot" to "Alimentation", "PrintingMode" to "Couleur",
    )

    val available: Boolean by lazy { runCatching { System.loadLibrary("canonjni"); true }.getOrDefault(false) }
    private var ready = false

    @JvmStatic private external fun nInit(dataPath: String, driver: String): String
    @JvmStatic private external fun nChoices(param: String, kv: Array<String>): Array<String>
    @JvmStatic private external fun nArea(kv: Array<String>): DoubleArray
    @JvmStatic private external fun nBegin(kv: Array<String>, w: Int, h: Int): String
    @JvmStatic private external fun nPage(rgb: ByteArray, w: Int, h: Int): ByteArray?
    @JvmStatic private external fun nEnd(): ByteArray
    @JvmStatic private external fun nLastError(): String

    /** Une option du pilote : nom technique, libellé, valeur par défaut. */
    data class Choice(val name: String, val text: String, val default: Boolean)

    /** Décompresse les données XML (une fois par version de l'appli) puis charge le modèle G3000. */
    @Synchronized
    fun init(ctx: Context) {
        if (ready) return
        if (!available) throw IOException("pilote intégré absent de cette version (compilation CI)")
        val dir = File(ctx.filesDir, "gutenprint")
        val stamp = File(dir, ".version")
        val ver = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toString()
        if (!stamp.exists() || stamp.readText() != ver) {
            dir.deleteRecursively(); dir.mkdirs()
            ZipInputStream(ctx.assets.open("gutenprint-data.zip")).use { zin ->
                generateSequence { zin.nextEntry }.forEach { e ->
                    val f = File(dir, e.name)
                    if (!f.canonicalPath.startsWith(dir.canonicalPath)) return@forEach
                    if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { zin.copyTo(it) } }
                }
            }
            stamp.writeText(ver)
        }
        // Dossier qui contient les fichiers XML (papers.xml, printers/…).
        val xml = dir.walkTopDown().firstOrNull { it.name == "papers.xml" }?.parentFile
            ?: dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "xml" } ?: dir
        var err = ""
        for (d in DRIVERS) { err = nInit(xml.absolutePath, d); if (err.isEmpty()) break }
        if (err.isNotEmpty()) throw IOException("Gutenprint : $err")
        ready = true
    }

    /** Réglages fins du pilote (écran « Réglage du pilote »). Valeurs neutres = comportement d'origine. */
    data class Tune(
        val brightness: Float = 1f, val contrast: Float = 1f, val gamma: Float = 1f,
        val density: Float = 1f, val saturation: Float = 1f,
        val cyan: Float = 1f, val magenta: Float = 1f, val yellow: Float = 1f,
        val imageType: String = "", val dither: String = "",
        val dpi: Int = 0, val shiftX: Float = 0f, val shiftY: Float = 0f, val scale: Float = 1f,
        val diag: Boolean = false,
        /** Séchage (s) avant chaque page suivante : évite de tacher la feuille déjà imprimée. */
        val dry: Int = 0,
    ) {
        /** Réglages d'origine (diagnostic exclu). */
        fun isDefault() = copy(diag = false) == Tune()
        fun resetColors() = Tune().let { d -> copy(brightness = d.brightness, contrast = d.contrast, gamma = d.gamma,
            density = d.density, saturation = d.saturation, cyan = d.cyan, magenta = d.magenta, yellow = d.yellow) }
        fun resetSharp() = copy(dpi = 0, imageType = "", dither = "")
        fun resetPos() = copy(shiftX = 0f, shiftY = 0f, scale = 1f)
    }

    /** Paramètres réels Gutenprint, ajoutés seulement s'ils diffèrent du neutre. */
    private fun Tune.kv(): List<String> = buildList {
        fun f(n: String, v: Float) { if (v != 1f) add("f:$n=$v") }
        f("Brightness", brightness); f("Contrast", contrast); f("Gamma", gamma)
        f("Density", density); f("Saturation", saturation)
        f("Cyan", cyan); f("Magenta", magenta); f("Yellow", yellow)
        if (imageType.isNotEmpty()) add("ImageType=$imageType")
        if (dither.isNotEmpty()) add("DitherAlgorithm=$dither")
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences("gp_tune", Context.MODE_PRIVATE)

    fun tune(ctx: Context): Tune = sp(ctx).let { p ->
        val d = Tune()
        Tune(
            p.getFloat("bri", d.brightness), p.getFloat("con", d.contrast), p.getFloat("gam", d.gamma),
            p.getFloat("den", d.density), p.getFloat("sat", d.saturation),
            p.getFloat("cya", d.cyan), p.getFloat("mag", d.magenta), p.getFloat("yel", d.yellow),
            p.getString("img", "") ?: "", p.getString("dit", "") ?: "",
            p.getInt("dpi", 0), p.getFloat("sx", 0f), p.getFloat("sy", 0f), p.getFloat("sc", 1f),
            p.getBoolean("diag", false), p.getInt("dry", 0),
        )
    }

    fun saveTune(ctx: Context, t: Tune) = sp(ctx).edit()
        .putFloat("bri", t.brightness).putFloat("con", t.contrast).putFloat("gam", t.gamma)
        .putFloat("den", t.density).putFloat("sat", t.saturation)
        .putFloat("cya", t.cyan).putFloat("mag", t.magenta).putFloat("yel", t.yellow)
        .putString("img", t.imageType).putString("dit", t.dither)
        .putInt("dpi", t.dpi).putFloat("sx", t.shiftX).putFloat("sy", t.shiftY).putFloat("sc", t.scale)
        .putBoolean("diag", t.diag).putInt("dry", t.dry).apply()

    private fun kv(sel: Map<String, String>, borderless: Boolean, t: Tune = Tune()): Array<String> =
        (sel.filterValues { it.isNotEmpty() }.map { (k, v) -> "$k=$v" } + t.kv() + "b:FullBleed=${if (borderless) 1 else 0}").toTypedArray()

    /** Marges non imprimables du pilote (mm) : gauche, haut, droite, bas. */
    suspend fun margins(ctx: Context, sel: Map<String, String>): FloatArray = withContext(Dispatchers.IO) {
        init(ctx)
        val a = nArea(kv(sel, false))
        val mm = 25.4f / 72f
        floatArrayOf((a[2] * mm).toFloat(), (a[5] * mm).toFloat(), ((a[0] - a[3]) * mm).toFloat(), ((a[1] - a[4]) * mm).toFloat())
    }

    /** Page d'essai : la mire d'étalonnage, imprimée par le pilote avec les réglages en cours. */
    suspend fun testPage(ctx: Context, ip: String, sel: Map<String, String>, dpi: Int, onStep: (String) -> Unit): String {
        val f = File(ctx.cacheDir, "gp-test.png")
        withContext(Dispatchers.IO) { f.outputStream().use { Calib.chart().compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return try { print(ctx, ip, Uri.fromFile(f), "image/png", sel, false, false, dpi, truePage = true, onStep = onStep) } finally { f.delete() }
    }

    /**
     * Paramétrage automatique : à partir de la mire imprimée par le pilote puis relue au scanner,
     * calcule de nouveaux réglages (échelle, position, gamma, densité, équilibre C/M/J).
     * Retourne les réglages proposés et un résumé lisible.
     */
    fun autoTune(t: Tune, r: Calib.Report): Pair<Tune, List<String>> {
        val notes = ArrayList<String>()
        fun c(v: Float, lo: Float, hi: Float) = ((v.coerceIn(lo, hi) * 100).roundToInt() / 100f)
        // Échelle : la mire est imprimée en taille réelle, avec l'échelle en cours.
        val s = (r.scaleX + r.scaleY) / 2
        val scale = c(t.scale / s, 0.9f, 1.1f)
        notes += "Échelle mesurée ${"%.1f".format(s * 100)} % → réglage ${"%.1f".format(scale * 100)} %"
        // Position : centre des repères attendu à (105 ; 148,5) mm.
        var sx = t.shiftX; var sy = t.shiftY
        r.centre?.let { (x, y) ->
            val dx = x - 105f; val dy = y - 148.5f
            sx = (((t.shiftX - dx).coerceIn(-10f, 10f)) * 2).roundToInt() / 2f
            sy = (((t.shiftY - dy).coerceIn(-10f, 10f)) * 2).roundToInt() / 2f
            notes += "Décalage mesuré ${"%+.1f".format(dx)} × ${"%+.1f".format(dy)} mm"
        } ?: run { notes += "Mire à l'envers : position non mesurée" }
        // Gamma : gris mesurés ≈ entrée^g. g > 1 = tons moyens trop sombres → gamma plus élevé (plus clair).
        val lo = r.curve.first().toFloat(); val hi = r.curve.last().toFloat()
        var gamma = t.gamma
        if (hi - lo > 60) {
            val gs = (2..8).mapNotNull { k ->
                val m = (r.curve[k] - lo) / (hi - lo)
                if (m in 0.02f..0.98f) (ln(m.toDouble()) / ln(k / 10.0)).toFloat() else null
            }
            if (gs.isNotEmpty()) {
                val g = gs.average().toFloat()
                gamma = c(t.gamma * g, 0.5f, 2f)
                notes += "Tons moyens : exposant ${"%.2f".format(g)} (1 = juste)"
            }
        }
        // Densité : noir trop clair → plus d'encre ; noir bouché et tons sombres écrasés → moins.
        var density = t.density
        if (lo > 55) density = c(t.density * (1 + (lo - 40) / 300), 0.5f, 1.5f)
        else if (lo < 15 && r.curve[1] < 25) density = c(t.density * 0.95f, 0.5f, 1.5f)
        notes += "Noir mesuré ${lo.roundToInt()} (idéal 20 à 45)"
        // Équilibre : gris moyens (30 à 70 %). Canal trop clair → encre complémentaire insuffisante.
        var cy = t.cyan; var ma = t.magenta; var ye = t.yellow
        val mid = r.greys.slice(3..7.coerceAtMost(r.greys.lastIndex))
        if (mid.isNotEmpty()) {
            fun f(ch: Int): Float {
                val ratios = mid.mapNotNull { g ->
                    val l = (g[0] + g[1] + g[2]) / 3f
                    if (l in 20f..235f && g[ch] in 5..250) (ln(l / 255.0) / ln(g[ch] / 255.0)).toFloat() else null
                }
                return if (ratios.isEmpty()) 1f else ratios.average().toFloat()
            }
            cy = c(t.cyan * f(0), 0.5f, 1.5f); ma = c(t.magenta * f(1), 0.5f, 1.5f); ye = c(t.yellow * f(2), 0.5f, 1.5f)
            notes += "Gris moyen R${mid[mid.size / 2][0]} V${mid[mid.size / 2][1]} B${mid[mid.size / 2][2]}"
        }
        notes += r.warnings
        return t.copy(scale = scale, shiftX = sx, shiftY = sy, gamma = gamma, density = density,
            cyan = cy, magenta = ma, yellow = ye) to notes
    }

    /**
     * Options de travail équivalentes au service Canon : copies, assemblage, plage de pages,
     * orientation, ordre inverse.
     */
    data class Job(
        val copies: Int = 1,
        val collate: Boolean = true,
        val pages: String = "",
        val orient: Orient = Orient.Auto,
        val reverse: Boolean = false,
        /** Repères de perforatrice ajoutés au bord de chaque feuille. */
        val punch: Punch = Punch.None,
        /** Recto-verso : repère au bord droit sur les pages paires. */
        val punchBack: Boolean = false,
        /** Une tâche par page ; arrêt dès que l'imprimante signale « plus de papier ». */
        val stopWhenEmpty: Boolean = false,
    )

    /** « 1-3, 5 » → indices 0, 1, 2, 4. Vide = toutes les pages. */
    fun parseRange(s: String, count: Int): List<Int> {
        if (s.isBlank()) return (0 until count).toList()
        val out = LinkedHashSet<Int>()
        s.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            val ab = part.split('-').map { it.trim() }
            val a = ab[0].toIntOrNull() ?: throw IOException("pages invalides : $part")
            val b = if (ab.size > 1) (ab[1].ifEmpty { "$count" }.toIntOrNull() ?: throw IOException("pages invalides : $part")) else a
            for (n in minOf(a, b)..maxOf(a, b)) if (n in 1..count) out += n - 1
        }
        if (out.isEmpty()) throw IOException("aucune page dans « $s » (document : $count p.)")
        return out.toList()
    }

    /** Ordre d'impression : plage, ordre inverse, copies assemblées ou groupées. */
    fun sequence(j: Job, count: Int): List<Int> {
        var l = parseRange(j.pages, count)
        if (j.reverse) l = l.reversed()
        val n = j.copies.coerceIn(1, 99)
        val seq = if (j.collate) List(n) { l }.flatten() else l.flatMap { i -> List(n) { i } }
        if (seq.size > 999) throw IOException("trop de pages (${seq.size}) : réduisez copies ou plage")
        return seq
    }

    /** Choix proposés par le pilote pour un paramètre (dépendent des autres réglages). */
    suspend fun choices(ctx: Context, param: String, sel: Map<String, String>): List<Choice> = withContext(Dispatchers.IO) {
        init(ctx)
        nChoices(param, kv(sel, false)).map { line ->
            val def = line.startsWith("*")
            val parts = line.removePrefix("*").split('\t', limit = 2)
            val n = parts[0]
            val t = parts.getOrElse(1) { n }
            Choice(n, t, def)
        }
    }

    /**
     * Imprime un PDF ou une image : pages rendues à la taille de la zone imprimable, converties par Gutenprint,
     * envoyées en BJNP. onStep reçoit la progression.
     */
    suspend fun print(
        ctx: Context, ip: String, uri: Uri, mime: String,
        sel: Map<String, String>, borderless: Boolean, fill: Boolean, dpi: Int,
        truePage: Boolean = false,
        job: Job = Job(),
        /** Correction d'étalonnage des fichiers ; false pour copies (déjà corrigées) et mire. */
        colorFix: Boolean = false,
        /** Usage du profil couleur (ColorProfiles.FILE…) ; null = Initial (mire, entretien). */
        profile: String? = if (colorFix) ColorProfiles.FILE else null,
        /** Profil imposé (essais du profil) ; prioritaire sur [profile]. */
        forced: ColorProfile? = null,
        onStep: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        init(ctx)
        // Profil couleur des fichiers (Initial = comportement d'origine).
        val prof = forced ?: profile?.let { use ->
            ColorProfiles.resolve(ctx, use, sel["MediaType"]) { Pages(ctx, uri, mime).use { ColorProfiles.classify(it.thumb(0)) } }
        } ?: ColorProfiles.initial
        val fix = if (colorFix && prof.calib) Calib.fileFix else null
        val plut = prof.pix()
        val t = prof.on(tune(ctx))
        val dpi = if (t.dpi > 0) t.dpi else dpi
        val k = kv(sel, borderless, t).let { if (prof.mode.isNotEmpty()) it + "ColorCorrection=${prof.mode}" else it }
        val a = nArea(k)    // largeur, hauteur page, gauche, droite, bas, haut (points)
        val wPt = a[3] - a[2]; val hPt = a[4] - a[5]
        if (wPt <= 0 || hPt <= 0) throw IOException("format refusé par le pilote")
        val w = (wPt * dpi / 72).toInt(); val h = (hPt * dpi / 72).toInt()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        fun step(m: String) { main.post { onStep(m) } }
        var sent = 0L
        var pagesSent = 0
        var stopped = false
        val head = java.io.ByteArrayOutputStream()
        fun note(d: ByteArray): ByteArray {
            sent += d.size
            if (head.size() < 600) head.write(d, 0, minOf(d.size, 600 - head.size()))
            return d
        }
        Pages(ctx, uri, mime).use { pages ->
            val page = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val rgb = ByteArray(w * h * 3)
            // Décalage (mm) et échelle réglés dans « Réglage du pilote ».
            val px = dpi / 25.4f
            // truePage : la feuille entière (taille réelle), marges comprises ; sinon la zone imprimable.
            val base = if (truePage) RectF(
                (-a[2] * dpi / 72).toFloat(), (-a[5] * dpi / 72).toFloat(),
                ((a[0] - a[2]) * dpi / 72).toFloat(), ((a[1] - a[5]) * dpi / 72).toFloat(),
            ) else RectF(0f, 0f, w.toFloat(), h.toFloat())
            val cx = base.centerX() + t.shiftX * px; val cy = base.centerY() + t.shiftY * px
            val bw = base.width() * t.scale / 2; val bh = base.height() * t.scale / 2
            val box = RectF(cx - bw, cy - bh, cx + bw, cy + bh)
            // Même case tournée d'un quart de tour, pour les pages en paysage.
            val boxL = RectF(cx - bh, cy - bw, cx + bh, cy + bw)
            val row = IntArray(w)
            val seq = sequence(job, pages.count)
            // Flux continu : chaque page est envoyée dès qu'elle est calculée ; l'imprimante démarre
            // pendant le calcul des suivantes.
            // Séchage : une tâche par page et pause entre les tâches (une tâche ouverte sans données
            // pourrait être abandonnée par l'imprimante).
            // Gutenprint n'entoure pas le flux G3000 du XML Canon (début/fin de travail, passage en mode
            // impression) : sans lui, la G3501 accepte les données mais n'imprime rien. On l'ajoute,
            // comme pour les commandes d'entretien.
            val groups = if ((t.dry > 0 || job.stopWhenEmpty) && seq.size > 1) seq.map { listOf(it) } else listOf(seq)
            var n = 0
            try {
                groups.forEachIndexed { gi, g ->
                    if (stopped) return@forEachIndexed
                    if (gi > 0 && job.stopWhenEmpty) {
                        step("page $n en cours d'impression…")
                        if (paperOut(ip)) { stopped = true; return@forEachIndexed }
                    }
                    if (gi > 0 && t.dry > 0) {
                        step("séchage ${t.dry} s avant la page ${n + 1}…")
                        kotlinx.coroutines.delay(t.dry * 1000L)
                    }
                    val err = nBegin(k, w, h)
                    if (err.isNotEmpty()) throw IOException("pilote : $err")
                    var fail: Exception? = null
                    val parts = kotlin.sequences.sequence {
                        yield(CanonTools.XML_START); yield(CanonTools.XML_MODE)
                        // Erreur de calcul : la tâche est quand même fermée proprement (pas de travail
                        // à moitié reçu bloqué dans l'imprimante), puis l'erreur est remontée.
                        try {
                            for (i in g) {
                                n++
                                step("préparation page $n/${seq.size}")
                                page.eraseColor(Color.WHITE)
                                val land = when (job.orient) {
                                    Orient.Portrait -> false
                                    Orient.Landscape -> true
                                    Orient.Auto -> pages.isWide(i)
                                }
                                val cv = Canvas(page)
                                if (land) {
                                    cv.save(); cv.rotate(-90f, cx, cy)
                                    pages.drawInto(i, cv, boxL, fill)
                                    cv.restore()
                                } else pages.drawInto(i, cv, box, fill)
                                if (job.punch != Punch.None) {
                                    // Coordonnées de la feuille entière (mm), marges non imprimables comprises.
                                    cv.save()
                                    cv.translate((-a[2] * dpi / 72).toFloat(), (-a[5] * dpi / 72).toFloat())
                                    cv.scale(px, px)
                                    job.punch.draw(cv, (a[0] * 25.4 / 72).toFloat(), (a[1] * 25.4 / 72).toFloat(), Punch.right(job.punchBack, n))
                                    cv.restore()
                                }
                                var p = 0
                                var chroma = 0L
                                for (y in 0 until h) {
                                    page.getPixels(row, 0, w, 0, y, w, 1)
                                    if (fix != null) Calib.fixRow(row, fix)
                                    if (plut != null) ColorProfiles.fixRow(row, plut)
                                    for (c in row) {
                                        val r = c shr 16 and 0xFF; val gg = c shr 8 and 0xFF; val b = c and 0xFF
                                        if (kotlin.math.abs(r - gg) > 28 || kotlin.math.abs(gg - b) > 28) chroma++
                                        rgb[p++] = r.toByte(); rgb[p++] = gg.toByte(); rgb[p++] = b.toByte()
                                    }
                                }
                                // Statistiques : page couleur si plus de 0,05 % de pixels colorés.
                                pagesSent++
                                runCatching { Usage.page(ctx, chroma > w.toLong() * h / 2000, sel["PageSize"].orEmpty()) }
                                val data = nPage(rgb, w, h) ?: throw IOException("pilote : ${nLastError().ifEmpty { "page refusée" }}")
                                step("envoi page $n/${seq.size} (${data.size / 1024} Ko)…")
                                yield(note(data))
                            }
                        } catch (e: Exception) {
                            ErrLog.add("Pilote Gutenprint (page $n)", e)
                            fail = e
                        }
                        yield(note(nEnd()))
                        yield(CanonTools.XML_END)
                    }
                    // Imprimante occupée (tâche précédente en cours) : on attend qu'elle se libère et on renvoie.
                    // Rien n'a été lu dans [parts] avant la connexion : la séquence repart de zéro sans doublon.
                    val until = System.currentTimeMillis() + 15 * 60_000L
                    while (true) {
                        try { Bjnp.send(ip, parts.asIterable(), title = "CanonHub", timeout = 120_000); break }
                        catch (e: BusyException) {
                            if (System.currentTimeMillis() > until) throw IOException("imprimante toujours occupée après 15 min")
                            step("imprimante occupée : attente de la fin de l'impression en cours…")
                            Bjnp.waitIdle(ip)
                        }
                    }
                    fail?.let { throw it }
                }
            } finally {
                page.recycle()
            }
        }
        val kb = sent / 1024
        // Suivi en arrière-plan : fin d'impression, bourrage, plus de papier, imprimante injoignable.
        PrintWatch.start(ctx, ip, "$pagesSent page(s) envoyée(s)")
        runCatching { if (stopped) Tray.empty(ctx) else Tray.used(ctx, pagesSent) }
        if (stopped) {
            val pwd = PrinterPrefs(ctx).ruiPassword
            // Mot de passe vide : Rui essaie le n° de série (PSE).
            val cancel = runCatching { Rui.cancel(ip, pwd); " Page en attente annulée." }.getOrDefault("")
            return@withContext "Bac vide après $pagesSent page(s) envoyée(s).${cancel.ifEmpty { " Appuyez sur Stop pour annuler la page en attente." }}"
        }
        if (!t.diag) return@withContext "Envoyé à l'imprimante par le pilote intégré ($kb Ko)." + Tray.warning(ctx)
        // Diagnostic : début du flux Gutenprint et état de l'imprimante 3 s après.
        val txt = head.toByteArray().map { val c = it.toInt() and 0xFF; if (c in 32..126) c.toChar() else if (c == 0x1B) '␛' else '·' }.joinToString("")
        kotlinx.coroutines.delay(3000)
        val st = runCatching { Bjnp.readable(Bjnp.status(ip)) }.getOrElse { "illisible" }
        "Envoyé à l'imprimante par le pilote intégré ($kb Ko).\nÉtat : $st\nDébut du flux : $txt"
    }

    /**
     * Attend la fin de la page en cours. Vrai si l'imprimante signale « plus de papier »,
     * faux une fois la page terminée (ou après 3 min sans réponse claire).
     */
    private suspend fun paperOut(ip: String): Boolean {
        val until = System.currentTimeMillis() + 180_000L
        kotlinx.coroutines.delay(1500)
        while (System.currentTimeMillis() < until) {
            val xml = runCatching { Bjnp.status(ip) }.getOrNull()
            if (xml != null) {
                val st = Bjnp.tag(xml, "ivec:status"); val det = Bjnp.tag(xml, "ivec:status_detail")
                val err = PrintWatch.problem(st, det)
                if (err == "plus de papier") return true
                val busy = st.lowercase().let { "print" in it || "busy" in it || "process" in it }
                if (!busy && err == null) return false
            }
            kotlinx.coroutines.delay(1500)
        }
        return false
    }

    /** Lecture du fichier par blocs de 64 Ko, une trame BJNP par bloc. */
    private fun chunks(f: File, size: Int = 65536) = Iterable {
        object : Iterator<ByteArray> {
            val ins = f.inputStream().buffered()
            var next = read()
            fun read(): ByteArray? {
                val b = ByteArray(size); val n = ins.read(b)
                return if (n <= 0) { ins.close(); null } else b.copyOf(n)
            }
            override fun hasNext() = next != null
            override fun next(): ByteArray { val r = next ?: throw NoSuchElementException(); next = read(); return r }
        }
    }

    /** Pages d'un PDF ou image unique, dessinées dans une case (ajustée ou remplie). */
    private class Pages(ctx: Context, uri: Uri, mime: String) : AutoCloseable {
        private val pfd: ParcelFileDescriptor? = if (mime == "application/pdf") ctx.contentResolver.openFileDescriptor(uri, "r") else null
        private val pdf = pfd?.let { PdfRenderer(it) }
        private val image: Bitmap? = if (pdf == null) {
            val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("fichier illisible")
            Images.decode(raw, 4000) ?: throw IOException("image illisible")
        } else null
        val count = pdf?.pageCount ?: 1

        /** Page plus large que haute (paysage). */
        fun isWide(i: Int): Boolean = image?.let { it.width > it.height } ?: pdf!!.openPage(i).use { it.width > it.height }

        fun drawInto(i: Int, c: Canvas, r: RectF, fill: Boolean) {
            val b = image ?: pdf!!.openPage(i).use { p ->
                val s = minOf(r.width() / p.width, r.height() / p.height) * (if (fill) 1.5f else 1f)
                val bmp = Bitmap.createBitmap((p.width * s).toInt().coerceAtLeast(1), (p.height * s).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                bmp
            }
            val sx = r.width() / b.width; val sy = r.height() / b.height
            val s = if (fill) maxOf(sx, sy) else minOf(sx, sy)
            val dw = b.width * s; val dh = b.height * s
            val dst = RectF(r.centerX() - dw / 2, r.centerY() - dh / 2, r.centerX() + dw / 2, r.centerY() + dh / 2)
            c.save(); c.clipRect(r); c.drawBitmap(b, null, dst, Paint(Paint.FILTER_BITMAP_FLAG)); c.restore()
            if (b !== image) b.recycle()
        }

        /** Miniature d'une page (détection du contenu). */
        fun thumb(i: Int): Bitmap {
            val b = Bitmap.createBitmap(300, 424, Bitmap.Config.ARGB_8888)
            b.eraseColor(Color.WHITE)
            drawInto(i, Canvas(b), RectF(0f, 0f, 300f, 424f), false)
            return b
        }

        override fun close() { pdf?.close(); pfd?.close() }
    }
}
