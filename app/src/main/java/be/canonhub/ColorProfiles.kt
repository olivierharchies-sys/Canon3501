package be.canonhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as UiCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Points X fixes des courbes (5 points). */
internal val XS = intArrayOf(0, 64, 128, 192, 255)
val IDENT_CURVE = listOf(0, 64, 128, 192, 255)
val IDENT_CURVES = List(4) { IDENT_CURVE }

/**
 * Profil couleur (pilote intégré). Valeurs relatives au réglage du pilote : 1,00 / 0 = neutre.
 * « Initial » (id [ColorProfiles.INIT]) = comportement d'origine, non modifiable.
 */
data class ColorProfile(
    val id: String, val name: String,
    val brightness: Float = 1f, val contrast: Float = 1f, val gamma: Float = 1f,
    val density: Float = 1f, val saturation: Float = 1f,
    val cyan: Float = 1f, val magenta: Float = 1f, val yellow: Float = 1f,
    /** −1 froid … +1 chaud. */
    val temp: Float = 0f,
    /** −1 vert … +1 magenta. */
    val tint: Float = 0f,
    val shadows: Float = 0f,
    val highlights: Float = 0f,
    /** Vivacité (saturation appliquée aux pixels) : −1 … +1. */
    val vivid: Float = 0f,
    /** Courbes : maître, rouge, vert, bleu ; 5 valeurs aux X 0/64/128/192/255. */
    val curves: List<List<Int>> = IDENT_CURVES,
    /** Étalonnage scanner/imprimante appliqué avant le profil. */
    val calib: Boolean = true,
    /** Mode couleur Gutenprint (ColorCorrection) ; vide = défaut. */
    val mode: String = "",
) {
    val isInitial get() = id == ColorProfiles.INIT

    /** Combine avec le réglage du pilote (multiplicatif, bornes Gutenprint). */
    fun on(t: Gutenprint.Tune): Gutenprint.Tune = if (isInitial) t else t.copy(
        brightness = (t.brightness * brightness).coerceIn(0f, 2f),
        contrast = (t.contrast * contrast).coerceIn(0f, 4f),
        gamma = (t.gamma * gamma).coerceIn(0.1f, 4f),
        density = (t.density * density).coerceIn(0.1f, 2f),
        saturation = (t.saturation * saturation).coerceIn(0f, 9f),
        cyan = (t.cyan * cyan).coerceIn(0f, 4f),
        magenta = (t.magenta * magenta).coerceIn(0f, 4f),
        yellow = (t.yellow * yellow).coerceIn(0f, 4f),
    )

    fun neutralPixels() = temp == 0f && tint == 0f && shadows == 0f && highlights == 0f && vivid == 0f && curves == IDENT_CURVES

    /** Même profil sans les réglages appliqués aux pixels. */
    fun driverOnly() = copy(temp = 0f, tint = 0f, shadows = 0f, highlights = 0f, vivid = 0f, curves = IDENT_CURVES)

    /** Traitement des pixels : LUT par canal + vivacité ; null si neutre. */
    fun pix(): ColorProfiles.Pix? {
        if (neutralPixels()) return null
        val gain = floatArrayOf(1 + 0.12f * temp, 1 - 0.12f * tint, 1 - 0.12f * temp)
        val master = ColorProfiles.curveLut(curves[0])
        val lut = Array(3) { c ->
            val ch = ColorProfiles.curveLut(curves[c + 1])
            IntArray(256) { v ->
                val x = v / 255f
                val s = 4 * x * (1 - x) * (1 - x)       // pic vers 1/3
                val h = 4 * x * x * (1 - x)             // pic vers 2/3
                val y = (x + 0.35f * shadows * s + 0.35f * highlights * h) * gain[c]
                master[ch[(y * 255).roundToInt().coerceIn(0, 255)]]
            }
        }
        return ColorProfiles.Pix(lut, ((1 + 0.5f * vivid) * 1024).roundToInt())
    }

    fun nudge(dt: Float = 0f, dn: Float = 0f, dl: Float = 0f, dv: Float = 0f, dsh: Float = 0f, dhi: Float = 0f) = copy(
        temp = (temp + dt).coerceIn(-1f, 1f), tint = (tint + dn).coerceIn(-1f, 1f),
        shadows = (shadows + dl + dsh).coerceIn(-1f, 1f), highlights = (highlights + dl + dhi).coerceIn(-1f, 1f),
        vivid = (vivid + dv).coerceIn(-1f, 1f),
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name)
        .put("bri", brightness.toDouble()).put("con", contrast.toDouble()).put("gam", gamma.toDouble())
        .put("den", density.toDouble()).put("sat", saturation.toDouble())
        .put("cya", cyan.toDouble()).put("mag", magenta.toDouble()).put("yel", yellow.toDouble())
        .put("tmp", temp.toDouble()).put("tnt", tint.toDouble())
        .put("sha", shadows.toDouble()).put("hig", highlights.toDouble()).put("viv", vivid.toDouble())
        .put("crv", curves.joinToString(";") { it.joinToString(",") })
        .put("cal", calib).put("mode", mode)

    companion object {
        fun of(o: JSONObject): ColorProfile {
            fun f(k: String, d: Float) = o.optDouble(k, d.toDouble()).toFloat()
            val crv = runCatching {
                o.optString("crv", "").split(';').map { l -> l.split(',').map { it.trim().toInt().coerceIn(0, 255) } }
                    .takeIf { it.size == 4 && it.all { c -> c.size == 5 } }
            }.getOrNull() ?: IDENT_CURVES
            return ColorProfile(
                o.getString("id"), o.optString("name", "Profil"),
                f("bri", 1f), f("con", 1f), f("gam", 1f), f("den", 1f), f("sat", 1f),
                f("cya", 1f), f("mag", 1f), f("yel", 1f),
                f("tmp", 0f), f("tnt", 0f), f("sha", 0f), f("hig", 0f), f("viv", 0f), crv,
                o.optBoolean("cal", true), o.optString("mode", ""),
            )
        }
    }
}

object ColorProfiles {
    const val INIT = "init"
    /** Choix « Auto » : profil du papier, sinon du contenu détecté, sinon Initial. */
    const val AUTO = "auto"
    /** Usages : chacun mémorise son profil actif. */
    const val FILE = "file"; const val COPY = "copy"; const val SCAN = "scan"; const val STUDIO = "studio"
    private val USES = listOf(FILE, COPY, SCAN, STUDIO)
    private fun key(use: String) = if (use == FILE) "active" else "active_$use"
    val initial = ColorProfile(INIT, "Initial")

    enum class Content(val label: String) { TEXT("Texte"), GRAPHIC("Graphique"), PHOTO("Photo") }

    class Pix(val lut: Array<IntArray>, val sat: Int)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("color_profiles", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<ColorProfile> = listOf(initial) + custom(ctx)

    private fun custom(ctx: Context): List<ColorProfile> = runCatching {
        val a = JSONArray(sp(ctx).getString("list", "[]"))
        List(a.length()) { ColorProfile.of(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun store(ctx: Context, l: List<ColorProfile>) {
        val a = JSONArray(); l.filterNot { it.isInitial }.forEach { a.put(it.toJson()) }
        sp(ctx).edit().putString("list", a.toString()).apply()
    }

    /** Enregistre ; l'ancienne version est gardée (historique). */
    fun save(ctx: Context, p: ColorProfile) {
        if (p.isInitial || p.id == AUTO) return
        val l = list(ctx)
        l.firstOrNull { it.id == p.id }?.takeIf { it != p }?.let { sp(ctx).edit().putString("hist_${p.id}", it.toJson().toString()).apply() }
        store(ctx, if (l.any { it.id == p.id }) l.map { if (it.id == p.id) p else it } else l + p)
    }

    fun previous(ctx: Context, id: String): ColorProfile? =
        sp(ctx).getString("hist_$id", null)?.let { runCatching { ColorProfile.of(JSONObject(it)) }.getOrNull() }

    fun delete(ctx: Context, id: String) {
        if (id == INIT || id == AUTO) return
        store(ctx, list(ctx).filterNot { it.id == id })
        USES.forEach { u -> if (activeId(ctx, u) == id) setActive(ctx, INIT, u) }
        setMappings(ctx, id, emptySet(), emptySet())
        sp(ctx).edit().remove("hist_$id").apply()
    }

    fun activeId(ctx: Context, use: String = FILE): String = sp(ctx).getString(key(use), INIT) ?: INIT
    fun setActive(ctx: Context, id: String, use: String = FILE) = sp(ctx).edit().putString(key(use), id).apply()
    fun active(ctx: Context, use: String = FILE): ColorProfile = list(ctx).firstOrNull { it.id == activeId(ctx, use) } ?: initial

    fun newId() = "p" + System.currentTimeMillis().toString(36)

    // ---------- Associations automatiques (papier, contenu) ----------

    fun papersOf(ctx: Context, id: String): Set<String> =
        sp(ctx).all.filter { (k, v) -> k.startsWith("paper_") && v == id }.keys.map { it.removePrefix("paper_") }.toSet()

    fun contentsOf(ctx: Context, id: String): Set<Content> =
        Content.entries.filter { sp(ctx).getString("content_${it.name}", null) == id }.toSet()

    fun setMappings(ctx: Context, id: String, papers: Set<String>, contents: Set<Content>) {
        val e = sp(ctx).edit()
        sp(ctx).all.forEach { (k, v) -> if ((k.startsWith("paper_") || k.startsWith("content_")) && v == id) e.remove(k) }
        papers.forEach { e.putString("paper_$it", id) }
        contents.forEach { e.putString("content_${it.name}", id) }
        e.apply()
    }

    private fun hasContentMap(ctx: Context) = Content.entries.any { sp(ctx).contains("content_${it.name}") }

    /**
     * Profil effectif pour un usage. En Auto : papier associé, sinon contenu détecté ([content] appelé
     * seulement si une association de contenu existe), sinon Initial.
     */
    fun resolve(ctx: Context, use: String, media: String?, content: () -> Content?): ColorProfile {
        if (activeId(ctx, use) != AUTO) return active(ctx, use)
        val all = list(ctx)
        media?.let { m -> sp(ctx).getString("paper_$m", null)?.let { id -> all.firstOrNull { it.id == id }?.let { return it } } }
        if (hasContentMap(ctx)) runCatching { content() }.getOrNull()?.let { c ->
            sp(ctx).getString("content_${c.name}", null)?.let { id -> all.firstOrNull { it.id == id }?.let { return it } }
        }
        return initial
    }

    /** Texte, graphique ou photo d'après une miniature de page. */
    fun classify(b: Bitmap): Content {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var white = 0; var dark = 0; var mid = 0; var chroma = 0
        val hues = HashSet<Int>()
        for (c in px) {
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255
            val mx = maxOf(r, g, bl); val mn = minOf(r, g, bl)
            when {
                mn > 235 -> white++
                mx < 90 && mx - mn < 30 -> dark++
                else -> { mid++; hues.add((r shr 5) * 64 + (g shr 5) * 8 + (bl shr 5)) }
            }
            if (mx - mn > 40) chroma++
        }
        val n = px.size.coerceAtLeast(1).toFloat()
        return when {
            mid / n > 0.35f && hues.size > 60 -> Content.PHOTO
            chroma / n < 0.02f && (mid + dark) / n < 0.3f -> Content.TEXT
            else -> Content.GRAPHIC
        }
    }

    // ---------- Pixels ----------

    /** Courbe lisse (Catmull-Rom) passant par 5 points. */
    fun curveLut(p: List<Int>): IntArray = IntArray(256) { v ->
        val k = (v / 64).coerceAtMost(3)
        val t = (v - XS[k]).toFloat() / (XS[k + 1] - XS[k])
        val p1 = p[k].toFloat(); val p2 = p[k + 1].toFloat()
        // Extrémités prolongées en ligne droite : courbe neutre = identité exacte (sinon hautes lumières +5).
        val p0 = if (k > 0) p[k - 1].toFloat() else 2 * p1 - p2
        val p3 = if (k < 3) p[k + 2].toFloat() else 2 * p2 - p1
        val y = 0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t)
        y.roundToInt().coerceIn(0, 255)
    }

    /** Applique le profil à une ligne ; le blanc pur reste blanc (pas d'encre sur le fond). */
    fun fixRow(row: IntArray, f: Pix) {
        val lr = f.lut[0]; val lg = f.lut[1]; val lb = f.lut[2]; val s = f.sat
        for (x in row.indices) {
            val c = row[x]
            if ((c and 0xFFFFFF) == 0xFFFFFF) continue
            var r = lr[(c shr 16) and 255]; var g = lg[(c shr 8) and 255]; var b = lb[c and 255]
            if (s != 1024) {
                val l = (77 * r + 150 * g + 29 * b) shr 8
                r = (l + ((r - l) * s shr 10)).coerceIn(0, 255)
                g = (l + ((g - l) * s shr 10)).coerceIn(0, 255)
                b = (l + ((b - l) * s shr 10)).coerceIn(0, 255)
            }
            row[x] = (c and -0x1000000) or (r shl 16) or (g shl 8) or b
        }
    }

    fun applyPix(src: Bitmap, f: Pix?): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        if (f == null) return out
        val w = out.width; val row = IntArray(w)
        for (y in 0 until out.height) { out.getPixels(row, 0, w, 0, y, w, 1); fixRow(row, f); out.setPixels(row, 0, w, 0, y, w, 1) }
        return out
    }

    /** Aperçu approximatif : étalonnage (option), pixels, puis réglages du pilote simulés. */
    fun preview(src: Bitmap, p: ColorProfile, calib: Boolean = false): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        val fix = if (calib && p.calib) Calib.fileFix else null
        if (fix != null) Calib.fixRow(px, fix)
        p.pix()?.let { fixRow(px, it) }
        val tone = FloatArray(256) { v ->
            var x = (v / 255f).pow(1f / p.gamma)
            x = (x - 0.5f) * p.contrast + 0.5f
            x *= p.brightness
            x = 1 - (1 - x.coerceIn(0f, 1f)) * p.density
            x.coerceIn(0f, 1f)
        }
        val ink = floatArrayOf(p.cyan, p.magenta, p.yellow)
        val ch = FloatArray(3)
        for (i in px.indices) {
            val c = px[i]
            if ((c and 0xFFFFFF) == 0xFFFFFF) continue
            ch[0] = tone[(c shr 16) and 255]; ch[1] = tone[(c shr 8) and 255]; ch[2] = tone[c and 255]
            val l = 0.299f * ch[0] + 0.587f * ch[1] + 0.114f * ch[2]
            for (k in 0..2) ch[k] = (1 - (1 - (l + (ch[k] - l) * p.saturation).coerceIn(0f, 1f)) * ink[k]).coerceIn(0f, 1f)
            px[i] = (c and -0x1000000) or ((ch[0] * 255).roundToInt() shl 16) or ((ch[1] * 255).roundToInt() shl 8) or (ch[2] * 255).roundToInt()
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    // ---------- Feuilles imprimées (A4, 150 dpi) ----------

    private const val SW = 1240; private const val SH = 1754

    private fun sheet(): Pair<Bitmap, Canvas> {
        val b = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888); b.eraseColor(android.graphics.Color.WHITE)
        return b to Canvas(b)
    }

    private fun text(size: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = android.graphics.Color.BLACK }

    /** Mire couleur : gris, spectre, rampes de saturation, tons chair. */
    fun chart(name: String): Bitmap {
        val (b, c) = sheet()
        val m = 70f; val wAll = SW - 2 * m
        c.drawText("Mire de profil : $name", m, 110f, text(44f))
        val fill = Paint()
        // Gris 11 pas.
        for (k in 0..10) {
            val v = 255 - k * 255 / 10; fill.color = android.graphics.Color.rgb(v, v, v)
            c.drawRect(m + k * wAll / 11, 150f, m + (k + 1) * wAll / 11, 280f, fill)
        }
        // Dégradé de gris continu.
        for (x in 0 until wAll.toInt()) {
            val v = 255 - x * 255 / wAll.toInt(); fill.color = android.graphics.Color.rgb(v, v, v)
            c.drawRect(m + x, 300f, m + x + 1, 370f, fill)
        }
        // Spectre : teinte en X, blanc → pur → noir en Y.
        val sw = wAll.toInt(); val shh = 460
        val spec = IntArray(sw * shh); val hsv = FloatArray(3)
        for (y in 0 until shh) for (x in 0 until sw) {
            val t = y.toFloat() / shh
            hsv[0] = 360f * x / sw
            if (t < 0.5f) { hsv[1] = t * 2; hsv[2] = 1f } else { hsv[1] = 1f; hsv[2] = 1 - (t - 0.5f) * 2 }
            spec[y * sw + x] = android.graphics.Color.HSVToColor(hsv)
        }
        c.drawBitmap(Bitmap.createBitmap(spec, sw, shh, Bitmap.Config.ARGB_8888), m, 400f, null)
        // Rampes de saturation R V B C M J.
        val prim = intArrayOf(0xFF0000, 0x00FF00, 0x0000FF, 0x00FFFF, 0xFF00FF, 0xFFFF00)
        prim.forEachIndexed { i, p ->
            val y0 = 900f + i * 70f
            for (k in 0..9) {
                val t = k / 9f
                val r = (128 + (((p shr 16) and 255) - 128) * t).roundToInt()
                val g = (128 + (((p shr 8) and 255) - 128) * t).roundToInt()
                val bl = (128 + ((p and 255) - 128) * t).roundToInt()
                fill.color = android.graphics.Color.rgb(r, g, bl)
                c.drawRect(m + k * wAll / 10, y0, m + (k + 1) * wAll / 10 - 4, y0 + 60f, fill)
            }
        }
        // Tons chair et couleurs mémoire.
        val mem = intArrayOf(0xF2D3C0, 0xE8B89A, 0xD19A78, 0xA8714F, 0x7A4A30, 0x4B2E1E, 0x6E9E3A, 0x3C6EB4, 0x87CEEB, 0xC8323C)
        mem.forEachIndexed { k, v ->
            fill.color = (0xFF shl 24) or v
            c.drawRect(m + k * wAll / 10, 1340f, m + (k + 1) * wAll / 10 - 4, 1480f, fill)
        }
        c.drawText("Gris · dégradé · spectre · saturation R V B C M J · tons chair et couleurs mémoire", m, 1540f, text(26f))
        c.drawText("Comparez avec la même mire imprimée en profil Initial.", m, 1580f, text(26f))
        return b
    }

    class Variant(val label: String, val dt: Float = 0f, val dn: Float = 0f, val dl: Float = 0f, val dv: Float = 0f)

    val VARIANTS = listOf(
        Variant("Plus froid", dt = -0.3f), Variant("Plus sombre", dl = -0.3f), Variant("Plus chaud", dt = 0.3f),
        Variant("Moins vif", dv = -0.3f), Variant("Actuel"), Variant("Plus vif", dv = 0.3f),
        Variant("Plus vert", dn = -0.3f), Variant("Plus clair", dl = 0.3f), Variant("Plus magenta", dn = 0.3f),
    )

    fun variant(p: ColorProfile, k: Int): ColorProfile = VARIANTS[k].let { v -> p.nudge(v.dt, v.dn, v.dl, v.dv) }

    /** Planche 3 × 3 : la photo avec 9 variantes (pixels), à imprimer avec p.driverOnly(). */
    fun variantSheet(photo: Bitmap, p: ColorProfile): Bitmap {
        val (b, c) = sheet()
        val m = 60f; val gap = 20f; val lab = 46f
        val cw = (SW - 2 * m - 2 * gap) / 3; val ch = (SH - 2 * m - 2 * gap - 80f) / 3 - lab
        c.drawText("Planche de variantes : ${p.name}", m, 80f, text(38f))
        // Recadrage central à la proportion de la case.
        val ar = cw / ch
        val srcW: Int; val srcH: Int
        if (photo.width.toFloat() / photo.height > ar) { srcH = photo.height; srcW = (photo.height * ar).toInt() } else { srcW = photo.width; srcH = (photo.width / ar).toInt() }
        val crop = Bitmap.createBitmap(photo, (photo.width - srcW) / 2, (photo.height - srcH) / 2, srcW, srcH)
        val cell = Bitmap.createScaledBitmap(crop, cw.toInt(), ch.toInt(), true)
        val t = text(28f)
        for (k in 0..8) {
            val x = m + (k % 3) * (cw + gap); val y = 120f + (k / 3) * (ch + lab + gap)
            val v = applyPix(cell, variant(p, k).pix())
            c.drawBitmap(v, x, y, null)
            c.drawText("${k + 1} · ${VARIANTS[k].label}", x, y + ch + 34f, t)
            v.recycle()
        }
        return b
    }

    // ---------- Correction d'après un tirage ----------

    /** Moyennes R G B, quartiles de luminance, chroma moyenne, nombre de pixels (blanc exclu). */
    private fun stats(b: Bitmap): FloatArray {
        val w = b.width; val h = b.height; val row = IntArray(w)
        val hist = IntArray(256)
        var sr = 0L; var sg = 0L; var sb = 0L; var sc = 0L; var n = 0L
        for (y in 0 until h step 2) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w step 2) {
                val c = row[x]
                val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255
                if (minOf(r, g, bl) > 235) continue
                sr += r; sg += g; sb += bl; sc += maxOf(r, g, bl) - minOf(r, g, bl); n++
                hist[(77 * r + 150 * g + 29 * bl) shr 8]++
            }
        }
        fun pct(q: Float): Float { var acc = 0L; val target = n * q; for (v in 0..255) { acc += hist[v]; if (acc >= target) return v.toFloat() }; return 255f }
        val d = n.coerceAtLeast(1).toFloat()
        return floatArrayOf(sr / d, sg / d, sb / d, pct(0.25f), pct(0.75f), sc / d, n.toFloat())
    }

    /** Écart original ↔ tirage scanné → réglages proposés (amortis). */
    fun fromReference(p: ColorProfile, orig: Bitmap, scan: Bitmap): Pair<ColorProfile, List<String>> {
        val o = stats(orig); val s = stats(scan)
        if (s[6] < 2000) throw IOException("tirage introuvable sur la vitre")
        val mean = ((s[0] + s[1] + s[2]) / 3).coerceAtLeast(30f)
        val dr = (o[0] - s[0]) / mean; val dg = (o[1] - s[1]) / mean; val db = (o[2] - s[2]) / mean
        val k = 0.8f
        val dt = ((dr - db) / 2 / 0.12f * k).coerceIn(-0.5f, 0.5f)
        val dn = (-(dg - (dr + db) / 2) / 0.12f * k).coerceIn(-0.5f, 0.5f)
        val dsh = ((o[3] - s[3]) / 255f / 0.21f * k).coerceIn(-0.5f, 0.5f)
        val dhi = ((o[4] - s[4]) / 255f / 0.21f * k).coerceIn(-0.5f, 0.5f)
        val dv = ((o[5] / s[5].coerceAtLeast(1f) - 1) / 0.5f * k).coerceIn(-0.5f, 0.5f)
        val n = p.nudge(dt = dt, dn = dn, dsh = dsh, dhi = dhi, dv = dv)
        val notes = buildList {
            fun d(label: String, v: Float, neg: String, pos: String) { if (abs(v) >= 0.03f) add("$label : ${if (v > 0) pos else neg} (${"%+.2f".format(v)})") }
            d("Température", dt, "plus froid", "plus chaud"); d("Teinte", dn, "plus vert", "plus magenta")
            d("Ombres", dsh, "plus sombres", "plus claires"); d("Hautes lumières", dhi, "plus sombres", "plus claires")
            d("Vivacité", dv, "moins vif", "plus vif")
            if (isEmpty()) add("Tirage fidèle : aucun changement nécessaire.")
        }
        return n to notes
    }

    // ---------- Impression ----------

    private fun a4Sel(ctx: Context): Map<String, String> =
        PrinterPrefs(ctx).gpSel + ("PageSize" to "A4") + ("PrintingMode" to "Color")

    suspend fun printSheet(ctx: Context, b: Bitmap, forced: ColorProfile, onStep: (String) -> Unit): String {
        val ip = PrinterPrefs(ctx).ip
        if (ip.isBlank()) throw IOException("adresse IP manquante")
        val f = File(ctx.cacheDir, "profil-${System.currentTimeMillis()}.png")
        withContext(Dispatchers.IO) { f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return try {
            Gutenprint.print(ctx, ip, Uri.fromFile(f), "image/png", a4Sel(ctx), borderless = false, fill = false, dpi = 300,
                truePage = true, job = Gutenprint.Job(orient = Orient.Portrait), colorFix = true, forced = forced, onStep = onStep)
                .also { markPrint(ctx) }
        } finally { f.delete() }
    }

    // ---------- Export / import ----------

    fun export(ctx: Context): String = JSONArray().also { a -> custom(ctx).forEach { a.put(it.toJson()) } }.toString(2)

    /** Importe (tableau ou objet) ; un même id remplace. Renvoie le nombre de profils. */
    fun importJson(ctx: Context, json: String): Int {
        val t = json.trim()
        val items = if (t.startsWith("[")) JSONArray(t).let { a -> List(a.length()) { a.getJSONObject(it) } } else listOf(JSONObject(t))
        val ps = items.map { ColorProfile.of(it) }.filterNot { it.isInitial || it.id == AUTO }
        if (ps.isEmpty()) throw IOException("aucun profil dans le fichier")
        ps.forEach { save(ctx, it) }
        return ps.size
    }

    // ---------- Aperçu d'un document ----------

    fun pageCount(ctx: Context, uri: Uri, mime: String): Int =
        if (mime == "application/pdf") ctx.contentResolver.openFileDescriptor(uri, "r")?.use { PdfRenderer(it).use { r -> r.pageCount } } ?: 1 else 1

    fun renderPage(ctx: Context, uri: Uri, mime: String, i: Int, max: Int): Bitmap? = runCatching {
        if (mime == "application/pdf") ctx.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
            PdfRenderer(fd).use { r ->
                r.openPage(i.coerceIn(0, r.pageCount - 1)).use { p ->
                    val s = max.toFloat() / maxOf(p.width, p.height)
                    val b = Bitmap.createBitmap((p.width * s).toInt().coerceAtLeast(1), (p.height * s).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    b.eraseColor(android.graphics.Color.WHITE)
                    p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); b
                }
            }
        } else ctx.contentResolver.openInputStream(uri)?.use { Images.decode(it.readBytes(), max) }
    }.getOrNull()
}
