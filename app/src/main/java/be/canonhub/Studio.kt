package be.canonhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Atelier « Créations » : cartes postales, cartes pliées, affiches, faire-part, collages,
 * cartes de visite. Document = une maquette (recto, verso éventuel) faite de calques libres,
 * imposée sur A4 à l'impression. Unités : mm.
 */

enum class SProduct(val label: String, val sub: String) {
    Postcard("Cartes postales", "Recto photo, verso correspondance"),
    Greeting("Cartes de vœux", "Pliées, intérieur personnalisé"),
    Poster("Affiches", "A4, A3 et A2 en mosaïque"),
    Invite("Faire-part / invitations", "Mariage, naissance, fête"),
    Collage("Collages / planches", "Grilles, photomaton, identité, étiquettes"),
    Business("Cartes de visite", "8,5×5,5 · 10 par feuille"),
}

/**
 * Format fini (mm), imposition sur A4 portrait (colonnes × lignes), recto-verso, pli
 * (0 aucun, 1 vertical, 2 horizontal), mosaïque d'affiche (colonnes × lignes de feuilles, feuilles en paysage),
 * grille fixe (planches prédécoupées : gauche, haut, pas X, pas Y).
 */
enum class SFormat(
    val product: SProduct, val label: String, val sub: String, val w: Float, val h: Float,
    val cols: Int = 1, val rows: Int = 1, val duplex: Boolean = false, val fold: Int = 0,
    val tc: Int = 0, val tr: Int = 0, val tileLand: Boolean = false,
    val grid: FloatArray? = null,
) {
    PostA6(SProduct.Postcard, "Carte A6", "14,8×10,5 · 4 par feuille", 148f, 105f, 2, 2, true),
    Post10x15(SProduct.Postcard, "Carte 10×15", "15×10 · 2 par feuille", 150f, 100f, 1, 2, true),
    PostSquare(SProduct.Postcard, "Carte carrée", "12×12 · 2 par feuille", 120f, 120f, 1, 2, true),
    GreetA5(SProduct.Greeting, "Pliée A5", "A4 plié en deux", 297f, 210f, 1, 1, true, 1),
    GreetA6(SProduct.Greeting, "Pliée A6", "A5 plié · 2 par feuille", 210f, 148f, 1, 2, true, 1),
    GreetTop(SProduct.Greeting, "Pliée en haut", "Ouverture vers le haut · 2 par feuille", 148f, 210f, 1, 2, true, 2),
    PosterA4(SProduct.Poster, "Affiche A4", "Portrait", 210f, 297f),
    PosterA4L(SProduct.Poster, "Affiche A4 paysage", "Paysage", 297f, 210f),
    PosterA3(SProduct.Poster, "Affiche A3", "2 feuilles à assembler", 297f, 420f, tc = 1, tr = 2, tileLand = true),
    PosterA2(SProduct.Poster, "Affiche A2", "4 feuilles à assembler", 420f, 594f, tc = 2, tr = 2),
    InviteA6(SProduct.Invite, "Carton A6", "14,8×10,5 · 4 par feuille", 148f, 105f, 2, 2, true),
    InviteA5(SProduct.Invite, "Faire-part A5", "Portrait · 2 par feuille", 148f, 210f, 1, 2, true),
    InviteSquare(SProduct.Invite, "Carré 14×14", "2 par feuille", 140f, 140f, 1, 2, true),
    CollageA4(SProduct.Collage, "Planche A4", "Portrait", 210f, 297f),
    CollageA4L(SProduct.Collage, "Planche A4 paysage", "Paysage", 297f, 210f),
    Booth(SProduct.Collage, "Photomaton", "Bandes 5×15 · 4 par feuille", 50f, 150f, 4, 1),
    IdPhoto(SProduct.Collage, "Photos d'identité", "3,5×4,5 · 30 par feuille", 35f, 45f, 5, 6),
    Labels(SProduct.Collage, "Étiquettes", "6,35×3,81 · 21 par feuille (L7160)", 63.5f, 38.1f, 3, 7,
        grid = floatArrayOf(7.21f, 15.15f, 66.04f, 38.1f)),
    Bookmark(SProduct.Collage, "Marque-pages", "5×18 · 4 par feuille", 50f, 180f, 4, 1, true),
    Business(SProduct.Business, "Carte de visite", "8,5×5,5 · 10 par feuille", 85f, 55f, 2, 5, true);

    val tiled get() = tc * tr > 1
    val cells get() = cols * rows
    fun sideNames(): List<String> = when {
        fold > 0 -> listOf("Extérieur", "Intérieur")
        duplex -> listOf("Recto", "Verso")
        else -> listOf("Page")
    }
}

enum class LKind { Photo, Text, Shape, Sticker, Qr }

enum class LShape(val label: String) {
    Rect("Rectangle"), Round("Arrondi"), Ellipse("Ellipse"), Line("Trait"),
    Heart("Cœur"), Star("Étoile"), Banner("Ruban"), Frame("Cadre"),
}

/** Rôle de couleur : suit le thème choisi (0 libre, 1 encre, 2 accent, 3 papier, 4 blanc sur photo). */
object Role { const val NONE = 0; const val INK = 1; const val ACCENT = 2; const val PAPER = 3; const val LIGHT = 4 }

object SIds {
    private var n = System.nanoTime()
    @Synchronized fun next(): Long = ++n
}

data class SLayer(
    val kind: LKind,
    val cx: Float, val cy: Float, val w: Float, val h: Float,
    val rot: Float = 0f, val alpha: Float = 1f, val locked: Boolean = false,
    val id: Long = SIds.next(),
    // Photo : cadrage (point focal, zoom), filtre, coins, ovale, bordure.
    val uri: String? = null, val fx: Float = 0.5f, val fy: Float = 0.5f, val zoom: Float = 1f,
    val filter: CalFilter = CalFilter.None, val corner: Float = 0f, val oval: Boolean = false,
    val border: Float = 0f, val borderColor: Long = 0xFFFFFFFF, val shadow: Boolean = false,
    // Texte (taille en mm), arc en degrés (0 = droit).
    val text: String = "", val font: CalFont = CalFont.Modern, val size: Float = 8f, val color: Long = 0xFF222222,
    val align: Int = 1, val bold: Boolean = false, val italic: Boolean = false, val arc: Float = 0f,
    val outline: Float = 0f, val outlineColor: Long = 0xFFFFFFFF, val spacing: Float = 0f,
    // Forme.
    val shape: LShape = LShape.Rect, val fill: Long = 0xFF3D6DF2, val stroke: Long = 0, val strokeW: Float = 0f,
    val role: Int = Role.NONE, val strokeRole: Int = Role.NONE,
) {
    val rect get() = RectF(-w / 2, -h / 2, w / 2, h / 2)
    val isSlot get() = kind == LKind.Photo && uri == null

    /** Point (mm, page) dans le calque (rotation comprise), avec marge [pad]. */
    fun hit(x: Float, y: Float, pad: Float = 0f): Boolean {
        val a = -rot * PI.toFloat() / 180f
        val dx = x - cx; val dy = y - cy
        val lx = dx * cos(a) - dy * sin(a); val ly = dx * sin(a) + dy * cos(a)
        return abs(lx) <= w / 2 + pad && abs(ly) <= h / 2 + pad
    }
}

data class SSide(
    val bg: Long = 0xFFFFFFFF, val bgRole: Int = Role.PAPER,
    val bgUri: String? = null, val bgBlur: Boolean = false,
    val layers: List<SLayer> = emptyList(),
)

data class SDoc(
    val format: SFormat,
    val sides: List<SSide>,
    val name: String = "",
    val pal: Int = 0,
) {
    val w get() = format.w
    val h get() = format.h
    fun side(i: Int) = sides.getOrElse(i) { SSide() }
    fun withSide(i: Int, f: (SSide) -> SSide) = copy(sides = sides.mapIndexed { k, s -> if (k == i) f(s) else s })
    fun withLayer(i: Int, id: Long, f: (SLayer) -> SLayer) = withSide(i) { s -> s.copy(layers = s.layers.map { if (it.id == id) f(it) else it }) }
    fun uris(): Set<String> = sides.flatMap { s -> s.layers.mapNotNull { it.uri } + listOfNotNull(s.bgUri) }.toSet()

    /** Applique un thème (palette) à tous les calques qui suivent un rôle. */
    fun themed(p: Int): SDoc {
        val pal = CAL_PALS[p.coerceIn(0, CAL_PALS.lastIndex)]
        fun col(r: Int, old: Long): Long = when (r) {
            Role.INK -> pal.ink.toLong() and 0xFFFFFFFFL
            Role.ACCENT -> pal.accent.toLong() and 0xFFFFFFFFL
            Role.PAPER -> pal.bg.toLong() and 0xFFFFFFFFL
            Role.LIGHT -> 0xFFFFFFFF
            else -> old
        }
        return copy(pal = p, sides = sides.map { s ->
            s.copy(
                bg = col(s.bgRole, s.bg),
                layers = s.layers.map { l ->
                    when (l.kind) {
                        LKind.Text, LKind.Qr, LKind.Sticker -> l.copy(color = col(l.role, l.color))
                        LKind.Shape -> l.copy(fill = col(l.role, l.fill), stroke = col(l.strokeRole, l.stroke))
                        LKind.Photo -> l.copy(borderColor = col(l.strokeRole, l.borderColor))
                    }
                },
            )
        })
    }
}

// ===================== Enregistrement JSON =====================

object StudioJson {
    fun layer(l: SLayer): JSONObject = JSONObject().apply {
        put("k", l.kind.name); put("cx", l.cx); put("cy", l.cy); put("w", l.w); put("h", l.h)
        put("rot", l.rot); put("a", l.alpha); put("lock", l.locked)
        l.uri?.let { put("uri", it) }
        put("fx", l.fx); put("fy", l.fy); put("z", l.zoom); put("flt", l.filter.name); put("cor", l.corner)
        put("ov", l.oval); put("bd", l.border); put("bdc", l.borderColor); put("sh", l.shadow)
        put("t", l.text); put("f", l.font.name); put("s", l.size); put("c", l.color); put("al", l.align)
        put("b", l.bold); put("i", l.italic); put("arc", l.arc); put("ol", l.outline); put("olc", l.outlineColor)
        put("sp", l.spacing); put("shp", l.shape.name); put("fi", l.fill); put("st", l.stroke); put("sw", l.strokeW)
        put("r", l.role); put("sr", l.strokeRole)
    }

    private inline fun <reified E : Enum<E>> en(s: String?, d: E): E = runCatching { enumValueOf<E>(s ?: "") }.getOrDefault(d)
    private fun JSONObject.f(k: String, d: Float) = optDouble(k, d.toDouble()).toFloat()

    fun layer(o: JSONObject) = SLayer(
        en(o.optString("k"), LKind.Text), o.f("cx", 0f), o.f("cy", 0f), o.f("w", 10f), o.f("h", 10f),
        o.f("rot", 0f), o.f("a", 1f), o.optBoolean("lock"),
        uri = if (o.has("uri")) o.getString("uri") else null,
        fx = o.f("fx", 0.5f), fy = o.f("fy", 0.5f), zoom = o.f("z", 1f), filter = en(o.optString("flt"), CalFilter.None),
        corner = o.f("cor", 0f), oval = o.optBoolean("ov"), border = o.f("bd", 0f), borderColor = o.optLong("bdc", 0xFFFFFFFF),
        shadow = o.optBoolean("sh"), text = o.optString("t"), font = en(o.optString("f"), CalFont.Modern),
        size = o.f("s", 8f), color = o.optLong("c", 0xFF222222), align = o.optInt("al", 1), bold = o.optBoolean("b"),
        italic = o.optBoolean("i"), arc = o.f("arc", 0f), outline = o.f("ol", 0f), outlineColor = o.optLong("olc", 0xFFFFFFFF),
        spacing = o.f("sp", 0f), shape = en(o.optString("shp"), LShape.Rect), fill = o.optLong("fi", 0xFF3D6DF2),
        stroke = o.optLong("st", 0), strokeW = o.f("sw", 0f), role = o.optInt("r"), strokeRole = o.optInt("sr"),
    )

    fun doc(d: SDoc): String = JSONObject().apply {
        put("v", 1); put("fmt", d.format.name); put("name", d.name); put("pal", d.pal)
        put("sides", JSONArray().apply {
            d.sides.forEach { s ->
                put(JSONObject().apply {
                    put("bg", s.bg); put("bgr", s.bgRole); s.bgUri?.let { put("bgu", it) }; put("bgb", s.bgBlur)
                    put("l", JSONArray().apply { s.layers.forEach { put(layer(it)) } })
                })
            }
        })
    }.toString()

    fun doc(txt: String): SDoc {
        val o = JSONObject(txt)
        val sa = o.getJSONArray("sides")
        val sides = (0 until sa.length()).map { i ->
            val s = sa.getJSONObject(i)
            val la = s.optJSONArray("l") ?: JSONArray()
            SSide(s.optLong("bg", 0xFFFFFFFF), s.optInt("bgr", Role.PAPER),
                if (s.has("bgu")) s.getString("bgu") else null, s.optBoolean("bgb"),
                (0 until la.length()).map { layer(la.getJSONObject(it)) })
        }
        return SDoc(en(o.optString("fmt"), SFormat.PostA6), sides, o.optString("name"), o.optInt("pal"))
    }
}

class StudioSaved(val name: String, val date: Long, val format: SFormat, val file: File)

object StudioProjects {
    private fun dir(ctx: Context) = File(ctx.filesDir, "studio").apply { mkdirs() }
    private fun safe(n: String) = n.replace(Regex("""[\\/:*?"<>|]"""), "_").take(60).ifBlank { "Création" }

    fun list(ctx: Context): List<StudioSaved> = dir(ctx).listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
        runCatching { val d = StudioJson.doc(f.readText()); StudioSaved(d.name.ifBlank { f.nameWithoutExtension }, f.lastModified(), d.format, f) }.getOrNull()
    }.sortedByDescending { it.date }

    fun save(ctx: Context, d: SDoc): String {
        val n = safe(d.name)
        File(dir(ctx), "$n.json").writeText(StudioJson.doc(d.copy(name = d.name.ifBlank { n })))
        return n
    }

    fun load(s: StudioSaved): SDoc = StudioJson.doc(s.file.readText())
    fun delete(s: StudioSaved) { s.file.delete() }
}

// ===================== Dessin =====================

object StudioDraw {
    /** Chargeur d'images : (uri, flou) → image ou null (pas encore chargée). */
    fun interface Img { fun get(uri: String, blur: Boolean): Bitmap? }

    private val qrCache = LruCache<String, BitMatrix>(16)

    fun qr(text: String): BitMatrix? = if (text.isBlank()) null else qrCache.get(text) ?: runCatching {
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.CHARACTER_SET to "UTF-8"))
    }.getOrNull()?.also { qrCache.put(text, it) }

    private fun c(l: Long) = l.toInt()

    /**
     * Dessine une face (origine en haut à gauche, mm). [bleed] : fond et calques collés au bord
     * prolongés au-delà du format (fond perdu). [edit] : cases photo vides visibles.
     */
    fun side(cv: Canvas, d: SDoc, s: SSide, img: Img, bleed: Float = 0f, edit: Boolean = false) {
        val w = d.w; val h = d.h
        val full = RectF(-bleed, -bleed, w + bleed, h + bleed)
        cv.drawRect(full, Paint().apply { color = c(s.bg) })
        s.bgUri?.let { u -> img.get(u, s.bgBlur)?.let { b -> cover(cv, b, full, 0.5f, 0.5f, 1f, null) } }
        s.layers.forEach { l -> layer(cv, l, img, edit, if (bleed > 0f) Bleed(w, h, bleed) else null) }
    }

    class Bleed(val w: Float, val h: Float, val b: Float)

    fun layer(cv: Canvas, l0: SLayer, img: Img, edit: Boolean, bl: Bleed? = null) {
        var l = l0
        // Calque droit collé à un bord : prolongé dans le fond perdu.
        if (bl != null && l.rot % 360f == 0f && (l.kind == LKind.Photo || l.kind == LKind.Shape)) {
            var left = l.cx - l.w / 2; var top = l.cy - l.h / 2; var right = l.cx + l.w / 2; var bottom = l.cy + l.h / 2
            val e = 0.6f
            if (left <= e) left = -bl.b
            if (top <= e) top = -bl.b
            if (right >= bl.w - e) right = bl.w + bl.b
            if (bottom >= bl.h - e) bottom = bl.h + bl.b
            l = l.copy(cx = (left + right) / 2, cy = (top + bottom) / 2, w = right - left, h = bottom - top)
        }
        val save = if (l.alpha < 0.999f) cv.saveLayerAlpha(null, (l.alpha * 255).toInt()) else cv.save()
        cv.translate(l.cx, l.cy); cv.rotate(l.rot)
        when (l.kind) {
            LKind.Photo -> photo(cv, l, img, edit)
            LKind.Text -> text(cv, l)
            LKind.Shape -> shape(cv, l)
            LKind.Sticker -> sticker(cv, l)
            LKind.Qr -> qrDraw(cv, l)
        }
        cv.restoreToCount(save)
    }

    private fun shadowPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55000000; maskFilter = BlurMaskFilter(1.2f, BlurMaskFilter.Blur.NORMAL)
    }

    fun framePath(l: SLayer): Path = Path().apply {
        val r = l.rect
        when {
            l.oval -> addOval(r, Path.Direction.CW)
            l.corner > 0f -> addRoundRect(r, l.corner, l.corner, Path.Direction.CW)
            else -> addRect(r, Path.Direction.CW)
        }
    }

    private fun photo(cv: Canvas, l: SLayer, img: Img, edit: Boolean) {
        val path = framePath(l)
        if (l.shadow) { cv.save(); cv.translate(0.8f, 1f); cv.drawPath(path, shadowPaint()); cv.restore() }
        val b = l.uri?.let { img.get(it, false) }
        if (b == null) {
            if (l.uri != null || edit) {
                cv.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE3E7EE.toInt() })
                if (edit && l.uri == null) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A94A6.toInt(); strokeWidth = 0.5f; style = Paint.Style.STROKE }
                    val k = min(l.w, l.h) * 0.12f
                    cv.drawLine(-k, 0f, k, 0f, p); cv.drawLine(0f, -k, 0f, k, p)
                }
            }
        } else {
            cv.save(); cv.clipPath(path)
            cover(cv, b, l.rect, l.fx, l.fy, l.zoom, l.filter.matrix()?.let { ColorMatrixColorFilter(it) })
            cv.restore()
        }
        if (l.border > 0f) {
            // Bordure intérieure : trait double largeur, découpé par le cadre.
            cv.save(); cv.clipPath(path)
            cv.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = l.border * 2; color = c(l.borderColor) })
            cv.restore()
        }
    }

    /** Image ajustée pour remplir [r], centrée sur le point focal (fx, fy), zoom ≥ 1. */
    fun cover(cv: Canvas, b: Bitmap, r: RectF, fx: Float, fy: Float, zoom: Float, cf: android.graphics.ColorFilter?) {
        val s = max(r.width() / b.width, r.height() / b.height) * zoom.coerceAtLeast(1f)
        val dw = b.width * s; val dh = b.height * s
        val left = r.left - (dw - r.width()) * fx.coerceIn(0f, 1f)
        val top = r.top - (dh - r.height()) * fy.coerceIn(0f, 1f)
        cv.drawBitmap(b, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { colorFilter = cf })
    }

    private const val K = 10f   // texte calculé en 1/10 mm (mises en page entières plus fines)

    fun faceOf(l: SLayer): Typeface =
        Typeface.create(l.font.family, (if (l.bold) Typeface.BOLD else 0) or (if (l.italic) Typeface.ITALIC else 0))

    fun textPaint(l: SLayer) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = faceOf(l); textSize = l.size * K; color = c(l.color); letterSpacing = l.spacing
    }

    private fun layout(l: SLayer, p: TextPaint): StaticLayout {
        val al = when (l.align) { 0 -> Layout.Alignment.ALIGN_NORMAL; 2 -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_CENTER }
        val t = l.text.ifEmpty { " " }
        return StaticLayout.Builder.obtain(t, 0, t.length, p, (l.w * K).toInt().coerceAtLeast(1))
            .setAlignment(al).setLineSpacing(0f, 1.05f).setIncludePad(false).build()
    }

    /** Hauteur (mm) nécessaire au texte dans la largeur du calque. */
    fun textHeight(l: SLayer): Float = if (l.arc != 0f) l.size * 1.4f else layout(l, textPaint(l)).height / K

    private fun text(cv: Canvas, l: SLayer) {
        val p = textPaint(l)
        cv.save(); cv.scale(1 / K, 1 / K)
        fun pass(dx: Float, dy: Float, col: Int, stroke: Float, draw: () -> Unit) {
            p.color = col
            p.style = if (stroke > 0f) Paint.Style.STROKE else Paint.Style.FILL
            p.strokeWidth = stroke; p.strokeJoin = Paint.Join.ROUND
            cv.save(); cv.translate(dx, dy); draw(); cv.restore()
        }
        if (l.arc == 0f) {
            val lay = layout(l, p)
            val top = -lay.height / 2f
            val left = -l.w * K / 2
            val d = { cv.save(); cv.translate(left, top); lay.draw(cv); cv.restore() }
            if (l.shadow) pass(l.size * 0.6f, l.size * 0.8f, 0x66000000, if (l.outline > 0) l.outline * 2 * K else 0f, d)
            if (l.outline > 0f) pass(0f, 0f, c(l.outlineColor), l.outline * 2 * K, d)
            pass(0f, 0f, c(l.color), 0f, d)
        } else {
            val s = l.text.replace('\n', ' ')
            val len = p.measureText(s).coerceAtLeast(1f)
            val sweep = abs(l.arc).coerceIn(10f, 340f)
            val r = len / (sweep * PI.toFloat() / 180f)
            val path = Path()
            val base = l.size * K * 0.35f
            if (l.arc > 0) {
                val o = RectF(-r, base, r, base + 2 * r)
                path.addArc(o, 270f - sweep / 2, sweep)
            } else {
                val o = RectF(-r, base - 2 * r, r, base)
                path.addArc(o, 90f + sweep / 2, -sweep)
            }
            val d = { cv.drawTextOnPath(s, path, 0f, 0f, p) }
            if (l.shadow) pass(l.size * 0.6f, l.size * 0.8f, 0x66000000, 0f, d)
            if (l.outline > 0f) pass(0f, 0f, c(l.outlineColor), l.outline * 2 * K, d)
            pass(0f, 0f, c(l.color), 0f, d)
        }
        cv.restore()
    }

    fun shapePath(sh: LShape, r: RectF, corner: Float): Path = Path().apply {
        val w = r.width(); val h = r.height()
        when (sh) {
            LShape.Rect, LShape.Frame -> addRect(r, Path.Direction.CW)
            LShape.Round -> { val k = if (corner > 0) corner else min(w, h) * 0.18f; addRoundRect(r, k, k, Path.Direction.CW) }
            LShape.Ellipse -> addOval(r, Path.Direction.CW)
            LShape.Line -> addRect(RectF(r.left, -h / 2, r.right, h / 2), Path.Direction.CW)
            LShape.Heart -> {
                moveTo(0f, r.bottom)
                cubicTo(-w * 0.55f, r.top + h * 0.62f, -w * 0.62f, r.top + h * 0.05f, -w * 0.25f, r.top)
                cubicTo(-w * 0.1f, r.top - h * 0.02f, 0f, r.top + h * 0.12f, 0f, r.top + h * 0.22f)
                cubicTo(0f, r.top + h * 0.12f, w * 0.1f, r.top - h * 0.02f, w * 0.25f, r.top)
                cubicTo(w * 0.62f, r.top + h * 0.05f, w * 0.55f, r.top + h * 0.62f, 0f, r.bottom)
                close()
            }
            LShape.Star -> {
                for (i in 0 until 10) {
                    val a = (-90f + 36f * i) * PI.toFloat() / 180f
                    val k = if (i % 2 == 0) 1f else 0.42f
                    val x = cos(a) * w / 2 * k; val y = sin(a) * h / 2 * k + h * 0.04f
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            LShape.Banner -> {
                val n = h * 0.5f
                moveTo(r.left, r.top); lineTo(r.right, r.top); lineTo(r.right - n * 0.6f, 0f); lineTo(r.right, r.bottom)
                lineTo(r.left, r.bottom); lineTo(r.left + n * 0.6f, 0f); close()
            }
        }
    }

    private fun shape(cv: Canvas, l: SLayer) {
        val path = shapePath(l.shape, l.rect, l.corner)
        if (l.shadow) { cv.save(); cv.translate(0.8f, 1f); cv.drawPath(path, shadowPaint()); cv.restore() }
        if (l.shape == LShape.Frame) {
            // Cadre : contour épais seulement (épaisseur = strokeW, couleur = remplissage).
            val t = l.strokeW.coerceAtLeast(0.5f)
            cv.drawRect(RectF(-l.w / 2 + t / 2, -l.h / 2 + t / 2, l.w / 2 - t / 2, l.h / 2 - t / 2),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = t; color = c(l.fill) })
            return
        }
        if ((l.fill ushr 24) != 0L) cv.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(l.fill) })
        if (l.strokeW > 0f && (l.stroke ushr 24) != 0L) cv.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = l.strokeW; color = c(l.stroke); strokeJoin = Paint.Join.ROUND
        })
    }

    private fun sticker(cv: Canvas, l: SLayer) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = min(l.w, l.h) * 0.85f * K; textAlign = Paint.Align.CENTER; color = c(l.color) }
        cv.save(); cv.scale(1 / K, 1 / K)
        val fm = p.fontMetrics
        cv.drawText(l.text, 0f, -(fm.ascent + fm.descent) / 2, p)
        cv.restore()
    }

    private fun qrDraw(cv: Canvas, l: SLayer) {
        val side = min(l.w, l.h)
        val r = RectF(-side / 2, -side / 2, side / 2, side / 2)
        cv.drawRect(r, Paint().apply { color = -1 })
        val m = qr(l.text) ?: run {
            cv.drawRect(r, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.4f; color = 0xFF999999.toInt() })
            return
        }
        val n = m.width
        val k = side / n
        val path = Path()
        for (y in 0 until n) for (x in 0 until n) if (m.get(x, y)) path.addRect(r.left + x * k, r.top + y * k, r.left + (x + 1) * k + 0.01f, r.top + (y + 1) * k + 0.01f, Path.Direction.CW)
        cv.drawPath(path, Paint().apply { color = c(l.color) })
    }

    /** Repères d'édition : zone sûre (3 mm), pli. */
    fun guides(cv: Canvas, d: SDoc, px: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.2f / px; color = 0x883D6DF2.toInt()
            pathEffect = DashPathEffect(floatArrayOf(6f / px, 5f / px), 0f)
        }
        if (d.format.grid == null && !d.format.tiled) cv.drawRect(3f, 3f, d.w - 3f, d.h - 3f, p)
        p.color = 0xCCE5484D.toInt()
        when (d.format.fold) {
            1 -> cv.drawLine(d.w / 2, 0f, d.w / 2, d.h, p)
            2 -> cv.drawLine(0f, d.h / 2, d.w, d.h / 2, p)
        }
        if (d.format.tiled) {
            val t = StudioPrint.tiles(d.format)
            p.color = 0x88F79009.toInt()
            t.cuts.forEach { (a, b) -> cv.drawLine(a.first, a.second, b.first, b.second, p) }
        }
    }

    /** Aperçu d'une face, [px] = plus grand côté. */
    fun preview(ctx: Context, d: SDoc, side: Int, px: Int, edit: Boolean = false): Bitmap {
        val k = px / max(d.w, d.h)
        val b = Bitmap.createBitmap((d.w * k).toInt().coerceAtLeast(1), (d.h * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val cv = Canvas(b); cv.scale(k, k)
        val mx = if (px > 500) 1200 else 400
        side(cv, d, d.side(side), loader(ctx, mx, true), 0f, edit)
        return b
    }

    fun loader(ctx: Context, max: Int, cache: Boolean): Img {
        val m = HashMap<String, Bitmap?>()
        return Img { u, blur ->
            val key = if (blur) "$u#b" else u
            m.getOrPut(key) {
                val b = CalImg.load(ctx, Uri.parse(u), if (blur) 400 else max, cache)
                if (blur && b != null) CalImg.blur(b) else b
            }
        }
    }
}

// ===================== Impression : imposition, fond perdu, mosaïque =====================

object StudioPrint {
    const val A4W = 210f
    const val A4H = 297f
    private const val M = 4f   // marge non imprimable prudente

    class Sheet(val cells: List<RectF>, val rotate: Boolean, val scale: Float, val bleed: Float)

    /** Cases sur la feuille A4 portrait (mm). [marks] : écart pour fond perdu et traits de coupe. */
    fun sheet(f: SFormat, marks: Boolean): Sheet {
        f.grid?.let { g ->
            val cells = (0 until f.rows).flatMap { r -> (0 until f.cols).map { k -> RectF(g[0] + k * g[2], g[1] + r * g[3], g[0] + k * g[2] + f.w, g[1] + r * g[3] + f.h) } }
            return Sheet(cells, false, 1f, 0f)
        }
        val aw = A4W - 2 * M; val ah = A4H - 2 * M
        val cw = aw / f.cols; val ch = ah / f.rows
        val rotate = (f.w > f.h * 1.02f) != (cw > ch * 1.02f) && f.w != f.h
        val pw = if (rotate) f.h else f.w; val ph = if (rotate) f.w else f.h
        val want = if (marks) 6f else 0f
        val gx = if (f.cols > 1) ((aw - f.cols * pw) / (f.cols - 1)).coerceIn(0f, want) else 0f
        val gy = if (f.rows > 1) ((ah - f.rows * ph) / (f.rows - 1)).coerceIn(0f, want) else 0f
        val s = min(1f, min((aw - (f.cols - 1) * gx) / (f.cols * pw), (ah - (f.rows - 1) * gy) / (f.rows * ph)))
        val bw = f.cols * pw * s + (f.cols - 1) * gx; val bh = f.rows * ph * s + (f.rows - 1) * gy
        val x0 = (A4W - bw) / 2; val y0 = (A4H - bh) / 2
        val cells = (0 until f.rows).flatMap { r ->
            (0 until f.cols).map { k ->
                val l = x0 + k * (pw * s + gx); val t = y0 + r * (ph * s + gy)
                RectF(l, t, l + pw * s, t + ph * s)
            }
        }
        val room = min(if (f.cols > 1) gx / 2 else x0, if (f.rows > 1) gy / 2 else y0)
        val bleed = if (marks) min(2f, room - 0.3f).coerceAtLeast(0f) / s else 0f
        return Sheet(cells, rotate, s, bleed)
    }

    class Tiles(val sheets: List<RectF>, val scale: Float, val land: Boolean, val cuts: List<Pair<Pair<Float, Float>, Pair<Float, Float>>>)

    private const val OV = 8f   // recouvrement entre feuilles (mm, à l'impression)

    /** Mosaïque : zones de l'affiche (mm de l'affiche) imprimées sur chaque feuille. */
    fun tiles(f: SFormat): Tiles {
        val (sw, sh) = if (f.tileLand) (A4H - 2 * M) to (A4W - 2 * M) else (A4W - 2 * M) to (A4H - 2 * M)
        val totW = f.tc * sw - (f.tc - 1) * OV; val totH = f.tr * sh - (f.tr - 1) * OV
        val s = min(1f, min(totW / f.w, totH / f.h))
        val tw = sw / s; val th = sh / s; val ov = OV / s
        val ox = (f.w - (f.tc * tw - (f.tc - 1) * ov)) / 2; val oy = (f.h - (f.tr * th - (f.tr - 1) * ov)) / 2
        val sheets = (0 until f.tr).flatMap { r -> (0 until f.tc).map { k -> RectF(ox + k * (tw - ov), oy + r * (th - ov), ox + k * (tw - ov) + tw, oy + r * (th - ov) + th) } }
        val cuts = ArrayList<Pair<Pair<Float, Float>, Pair<Float, Float>>>()
        for (k in 1 until f.tc) { val x = ox + k * (tw - ov) + ov / 2; cuts += (x to 0f) to (x to f.h) }
        for (r in 1 until f.tr) { val y = oy + r * (th - ov) + ov / 2; cuts += (0f to y) to (f.w to y) }
        return Tiles(sheets, s, f.tileLand, cuts)
    }

    /** Échelle réelle imprimée (1 = taille exacte). */
    fun scaleOf(f: SFormat): Float = if (f.tiled) tiles(f).scale else sheet(f, true).scale

    /**
     * PDF A4 portrait. [sides] : faces à imprimer (indices) ; les faces > 0 d'un recto-verso sont
     * placées pour une feuille retournée « comme une page de livre » (gauche ↔ droite).
     * [fill] : feuille remplie d'exemplaires ; sinon un seul. [dx], [dy] : décalage du verso (mm).
     */
    fun pdf(ctx: Context, d: SDoc, sides: List<Int>, fill: Boolean, marks: Boolean, dx: Float, dy: Float, onStep: (String) -> Unit): File {
        val pt = 72f / 25.4f
        val doc = PdfDocument()
        var n = 0
        val f = d.format
        val maxPx = (max(f.w, f.h) / 25.4f * 300).toInt().coerceIn(600, 3200)
        val img = StudioDraw.loader(ctx, maxPx, false)
        try {
            sides.forEach { si ->
                val back = si > 0 && (f.duplex || f.fold > 0)
                if (f.tiled) {
                    val t = tiles(f)
                    t.sheets.forEachIndexed { ti, r ->
                        onStep("Feuille ${ti + 1}/${t.sheets.size}…")
                        val page = doc.startPage(PdfDocument.PageInfo.Builder((A4W * pt).toInt(), (A4H * pt).toInt(), ++n).create())
                        val cv = page.canvas; cv.scale(pt, pt)
                        cv.save()
                        if (t.land) { cv.translate(A4W, 0f); cv.rotate(90f) }
                        cv.translate(M, M); cv.scale(t.scale, t.scale); cv.translate(-r.left, -r.top)
                        cv.clipRect(r)
                        StudioDraw.side(cv, d, d.side(si), img, 0f)
                        cv.restore()
                        tileMarks(cv, t, ti, f)
                        doc.finishPage(page)
                    }
                    return@forEach
                }
                onStep("Préparation : ${f.sideNames().getOrElse(si) { "page" }}…")
                val sh = sheet(f, marks)
                val page = doc.startPage(PdfDocument.PageInfo.Builder((A4W * pt).toInt(), (A4H * pt).toInt(), ++n).create())
                val cv = page.canvas; cv.scale(pt, pt)
                if (back) cv.translate(dx, dy)
                val cells = if (fill) sh.cells else sh.cells.take(1)
                cells.forEach { c0 ->
                    val cell = if (back && f.grid == null) RectF(A4W - c0.right, c0.top, A4W - c0.left, c0.bottom) else c0
                    cv.save()
                    cv.translate(cell.left, cell.top); cv.scale(sh.scale, sh.scale)
                    if (sh.rotate) {
                        // Feuille retournée gauche ↔ droite : une case tournée doit l'être de 180° de plus.
                        if (back) { cv.translate(0f, f.w); cv.rotate(-90f) } else { cv.translate(f.h, 0f); cv.rotate(90f) }
                    }
                    cv.clipRect(-sh.bleed, -sh.bleed, f.w + sh.bleed, f.h + sh.bleed)
                    StudioDraw.side(cv, d, d.side(si), img, sh.bleed)
                    cv.restore()
                    if (marks && f.grid == null) {
                        val b = sh.bleed * sh.scale
                        marksOutside(cv, cell, RectF(cell.left - b, cell.top - b, cell.right + b, cell.bottom + b))
                    }
                }
                if (f.fold > 0 && marks) foldMarks(cv, sh, f, back)
                doc.finishPage(page)
            }
            val dir = File(ctx.cacheDir, "creations").apply { mkdirs() }
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 600_000 }?.forEach { it.delete() }
            val out = File(dir, "Creation-${f.name}-${System.currentTimeMillis()}.pdf")
            out.outputStream().use { doc.writeTo(it) }
            return out
        } finally { doc.close() }
    }

    /** Traits de coupe placés hors du fond perdu (prolongent les bords de coupe). */
    private fun marksOutside(cv: Canvas, cut: RectF, outer: RectF) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF888888.toInt(); strokeWidth = 0.15f }
        val l = 3f
        val gx = cut.left - outer.left + 0.5f; val gy = cut.top - outer.top + 0.5f
        listOf(cut.left to -1, cut.right to 1).forEach { (x, sx) ->
            listOf(cut.top to -1, cut.bottom to 1).forEach { (y, sy) ->
                cv.drawLine(x, y + sy * gy, x, y + sy * (gy + l), p)
                cv.drawLine(x + sx * gx, y, x + sx * (gx + l), y, p)
            }
        }
    }

    private fun foldMarks(cv: Canvas, sh: Sheet, f: SFormat, back: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFAAAAAA.toInt(); strokeWidth = 0.15f; pathEffect = DashPathEffect(floatArrayOf(1f, 1f), 0f) }
        sh.cells.forEach { c0 ->
            val cell = if (back) RectF(A4W - c0.right, c0.top, A4W - c0.left, c0.bottom) else c0
            // Pli vertical du format → horizontal sur la feuille si la case est tournée.
            val vertical = (f.fold == 1) != sh.rotate
            if (vertical) { val x = cell.centerX(); cv.drawLine(x, cell.top - 6f, x, cell.top - 2f, p); cv.drawLine(x, cell.bottom + 2f, x, cell.bottom + 6f, p) }
            else { val y = cell.centerY(); cv.drawLine(cell.left - 6f, y, cell.left - 2f, y, p); cv.drawLine(cell.right + 2f, y, cell.right + 6f, y, p) }
        }
    }

    private fun tileMarks(cv: Canvas, t: Tiles, i: Int, f: SFormat) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF888888.toInt(); textSize = 3f }
        val col = i % f.tc; val row = i / f.tc
        val lab = "${('A' + row)}${col + 1}  ·  ${i + 1}/${t.sheets.size}  ·  recouvrement ${OV.toInt()} mm"
        cv.save()
        if (t.land) { cv.translate(A4W, 0f); cv.rotate(90f) }
        val (w, h) = if (t.land) A4H to A4W else A4W to A4H
        cv.drawText(lab, M + 1f, h - 1.2f, p)
        // Repères de recouvrement (bord intérieur des zones communes).
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99888888.toInt(); strokeWidth = 0.15f; pathEffect = DashPathEffect(floatArrayOf(2f, 1.5f), 0f) }
        if (col < f.tc - 1) cv.drawLine(w - M - OV, M, w - M - OV, h - M, lp)
        if (row < f.tr - 1) cv.drawLine(M, h - M - OV, w - M, h - M - OV, lp)
        cv.restore()
    }

    /** Feuille de test d'alignement recto-verso : croix aux mêmes positions sur les deux faces. */
    fun duplexTest(ctx: Context, back: Boolean, dx: Float, dy: Float): File {
        val pt = 72f / 25.4f
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder((A4W * pt).toInt(), (A4H * pt).toInt(), 1).create())
            val cv = page.canvas; cv.scale(pt, pt)
            if (back) cv.translate(dx, dy)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (back) 0xFFE5484D.toInt() else 0xFF000000.toInt(); strokeWidth = 0.3f; textSize = 5f }
            listOf(30f to 30f, 180f to 30f, 105f to 148.5f, 30f to 267f, 180f to 267f).forEach { (x0, y0) ->
                val x = if (back) A4W - x0 else x0
                cv.drawLine(x - 10f, y0, x + 10f, y0, p); cv.drawLine(x, y0 - 10f, x, y0 + 10f, p)
                for (k in 1..4) { cv.drawLine(x + k * 2f, y0 - 1.2f, x + k * 2f, y0 + 1.2f, p); cv.drawLine(x - 1.2f, y0 + k * 2f, x + 1.2f, y0 + k * 2f, p) }
            }
            p.textAlign = Paint.Align.CENTER
            cv.drawText(if (back) "VERSO (rouge) : les croix doivent couvrir celles du recto" else "RECTO : ce bord entre en premier", 105f, 60f, p)
            doc.finishPage(page)
            val out = File(File(ctx.cacheDir, "creations").apply { mkdirs() }, "test-recto-verso-${if (back) 2 else 1}.pdf")
            out.outputStream().use { doc.writeTo(it) }
            return out
        } finally { doc.close() }
    }
}
