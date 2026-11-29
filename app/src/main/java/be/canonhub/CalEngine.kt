package be.canonhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ===================== Modèle =====================

enum class CalKind { Month, Year, Week, Pocket }

/** Formats : taille de page en mm, et imposition sur A4 (colonnes × lignes). */
enum class CalFormat(val label: String, val sub: String, val w: Float, val h: Float, val kind: CalKind, val cols: Int, val rows: Int) {
    WallA4("Mural A4", "12 mois + couverture", 210f, 297f, CalKind.Month, 1, 1),
    WallA4L("Mural A4 paysage", "12 mois + couverture", 297f, 210f, CalKind.Month, 1, 1),
    WallA3("Mural A3", "Imprimeur, ou réduit en A4", 297f, 420f, CalKind.Month, 1, 1),
    Desk("Bureau / chevalet", "A5 paysage, 2 par feuille", 210f, 148.5f, CalKind.Month, 1, 2),
    Year("Annuel 1 page", "A4 paysage, 12 mois", 297f, 210f, CalKind.Year, 1, 1),
    Postcard("Carte postale mois", "10,5×14,8 · 4 par feuille", 148.5f, 105f, CalKind.Month, 2, 2),
    Weekly("Carte postale semaine", "53 semaines · 4 par feuille", 148.5f, 105f, CalKind.Week, 2, 2),
    Pocket("Poche", "Carte 8,6×5,4 · 10 par feuille", 85.6f, 54f, CalKind.Pocket, 2, 5);

    val imposed get() = cols * rows > 1
    val land get() = w > h * 1.15f
}

enum class CalLayout(val label: String) {
    PhotoTop("Photo en haut"), Band("Bandeau"), Full("Pleine page"), Left("Côte à côte"),
    Polaroid("Polaroïd"), Circle("Médaillon"), Collage("Collage"), Minimal("Agenda"),
    Frame("Cadre"), Arch("Arche"), Magazine("Magazine"), Stamp("Timbre");

    val single get() = this == Polaroid || this == Circle || this == Stamp || this == Arch
}

class CalPal(val name: String, bg: Long, ink: Long, accent: Long, weekend: Long, holiday: Long, line: Long) {
    val bg = bg.toInt(); val ink = ink.toInt(); val accent = accent.toInt()
    val weekend = weekend.toInt(); val holiday = holiday.toInt(); val line = line.toInt()

    private fun l(c: Int) = c.toLong() and 0xFFFFFFFFL
    fun withAccent(a: Int) = CalPal(name, l(bg), l(ink), l(a), l(weekend), l(holiday), l(line))

    /** Fond remplacé : encre et filets corrigés si le contraste ne suffit plus. */
    fun withBg(b: Int): CalPal {
        val dark = lum(b) < 0.45f
        val ok = (lum(ink) < 0.5f) != dark
        if (ok) return CalPal(name, l(b), l(ink), l(accent), l(weekend), l(holiday), l(line))
        return CalPal(name, l(b), if (dark) 0xFFF2F2F2 else 0xFF1E1E1E, l(accent),
            if (dark) 0xFFB5BCCB else 0xFF6B7280, l(holiday), if (dark) 0xFF4A5163 else 0xFFDDDDDD)
    }

    companion object {
        fun lum(c: Int) = (0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)) / 255f
    }
}

/** Fonds proposés (remplacent celui du thème). */
val CAL_BGS = listOf(
    0xFFFFFFFF, 0xFFFFF8F0, 0xFFF4ECD8, 0xFFE9DCC6, 0xFFEFF6FF, 0xFFF0F7EE, 0xFFFDF0F5, 0xFFF5F0FF,
    0xFFFFF6D6, 0xFF1B1F2A, 0xFF12304A, 0xFF1E3A2B, 0xFF2E2547, 0xFF3B2A20, 0xFF000000,
)

enum class CalPattern(val label: String) {
    None("Uni"), Dots("Points"), Polka("Pois"), Stripes("Rayures"), Grid("Quadrillage"),
    Chevron("Chevrons"), Waves("Vagues"), Confetti("Confettis"),
}

/** Cadrage libre d'une photo : position (0–1 dans la marge de recadrage) et zoom. */
data class CalFocus(val x: Float = 0.5f, val y: Float = 0.5f, val zoom: Float = 1f)

/** Zone photo dessinée (mm), pour le cadrage au doigt. [dw]×[dh] = taille de l'image entière à l'écran. */
class CalHit(val idx: Int, val r: RectF, val dw: Float, val dh: Float)

/** Couleurs d'accent proposées (remplacent celle du thème). */
val CAL_ACCENTS = listOf(
    0xFF3D6DF2, 0xFF0A9396, 0xFF12B76A, 0xFF4F7A3A, 0xFFF2A900, 0xFFF79009,
    0xFFD35400, 0xFFE5484D, 0xFFB3202A, 0xFFFF2E88, 0xFF7B61C9, 0xFF8B5E34, 0xFF000000,
)

/** Filtres photo (appliqués à toutes les photos, ou à une page). */
enum class CalFilter(val label: String) {
    None("Aucun"), BW("N&B"), Sepia("Sépia"), Vivid("Vif"), Soft("Doux"), Warm("Chaud"), Cool("Froid"), Fade("Rétro");

    fun matrix(): ColorMatrix? {
        fun sat(v: Float) = ColorMatrix().apply { setSaturation(v) }
        fun scale(r: Float, g: Float, b: Float) = ColorMatrix().apply { setScale(r, g, b, 1f) }
        fun con(k: Float, add: Float = 0f) = ColorMatrix(floatArrayOf(
            k, 0f, 0f, 0f, (1 - k) * 128 + add, 0f, k, 0f, 0f, (1 - k) * 128 + add,
            0f, 0f, k, 0f, (1 - k) * 128 + add, 0f, 0f, 0f, 1f, 0f,
        ))
        return when (this) {
            None -> null
            BW -> sat(0f).apply { postConcat(con(1.08f)) }
            Sepia -> sat(0f).apply { postConcat(scale(1.07f, 0.94f, 0.76f)) }
            Vivid -> sat(1.35f).apply { postConcat(con(1.1f)) }
            Soft -> sat(0.8f).apply { postConcat(con(0.88f, 10f)) }
            Warm -> scale(1.08f, 1.0f, 0.88f)
            Cool -> scale(0.9f, 1.0f, 1.1f)
            Fade -> sat(0.65f).apply { postConcat(con(0.8f, 14f)); postConcat(scale(1.04f, 1.0f, 0.92f)) }
        }
    }
}

val CAL_PALS = listOf(
    CalPal("Classique", 0xFFFFFFFF, 0xFF222222, 0xFF3D6DF2, 0xFF7A8699, 0xFFE5484D, 0xFFDDDDDD),
    CalPal("Nuit", 0xFF1B1F2A, 0xFFF1F1F1, 0xFFFFC857, 0xFF9AA3B5, 0xFFFF7B7B, 0xFF3A4154),
    CalPal("Pastel", 0xFFFFF8F3, 0xFF4A4458, 0xFFE59CB4, 0xFF9B8FB0, 0xFFE07A5F, 0xFFF0E1E7),
    CalPal("Nature", 0xFFF6F8F1, 0xFF233024, 0xFF4F7A3A, 0xFF7D8F6E, 0xFFC0392B, 0xFFDCE5D2),
    CalPal("Océan", 0xFFF2F8FB, 0xFF12304A, 0xFF0A9396, 0xFF5D7A8C, 0xFFE76F51, 0xFFD3E6EE),
    CalPal("Automne", 0xFFFFF7EE, 0xFF3B2A20, 0xFFD35400, 0xFF9C7A62, 0xFFB71C1C, 0xFFF0DFCC),
    CalPal("Hiver", 0xFFF7FAFF, 0xFF1F2D4D, 0xFF5B8DEF, 0xFF8A9BB8, 0xFFD64545, 0xFFDFE7F5),
    CalPal("Noël", 0xFFFDFBF7, 0xFF1E3A2B, 0xFFB3202A, 0xFF557A63, 0xFFB3202A, 0xFFE7DFD3),
    CalPal("Kraft", 0xFFE9DCC6, 0xFF3A2F24, 0xFF8B5E34, 0xFF7A6A58, 0xFFA23B2A, 0xFFD3C3A8),
    CalPal("Pop", 0xFFFFFFFF, 0xFF111111, 0xFFFF2E88, 0xFF7B4DFF, 0xFFFF8A00, 0xFFEFEFEF),
    CalPal("Noir et blanc", 0xFFFFFFFF, 0xFF000000, 0xFF000000, 0xFF666666, 0xFF000000, 0xFFCCCCCC),
    CalPal("Vintage", 0xFFF4ECD8, 0xFF4B3B2F, 0xFF9C6644, 0xFF8C7A66, 0xFFA4493D, 0xFFE2D5BA),
    CalPal("Lavande", 0xFFF8F5FF, 0xFF2E2547, 0xFF7B61C9, 0xFF8E86A8, 0xFFD14D72, 0xFFE6E0F5),
    CalPal("Soleil", 0xFFFFFCF0, 0xFF332A12, 0xFFF2A900, 0xFF8F7F55, 0xFFE4572E, 0xFFF3EBCC),
)

enum class CalFont(val label: String, val family: String, val bold: Boolean) {
    Modern("Moderne", "sans-serif", true), Elegant("Élégant", "serif", false), Script("Manuscrit", "cursive", false),
    Condensed("Condensé", "sans-serif-condensed", true), Light("Fin", "sans-serif-light", false),
    Black("Affiche", "sans-serif-black", false), Mono("Machine", "monospace", false), Book("Livre", "serif", true);

    fun face(b: Boolean = bold): Typeface = Typeface.create(family, if (b) Typeface.BOLD else Typeface.NORMAL)
}

data class CalStyle(
    val layout: CalLayout = CalLayout.PhotoTop,
    val pal: Int = 0,
    val font: CalFont = CalFont.Modern,
    val boxes: Boolean = true,
    val weekNums: Boolean = false,
    /** Accent personnalisé (ARGB), null = celui du thème. */
    val accent: Long? = null,
    val filter: CalFilter = CalFilter.None,
    /** Taille des titres : 0 petit, 1 normal, 2 grand. */
    val titleSize: Int = 1,
    /** Semaine commençant le dimanche. */
    val sunday: Boolean = false,
    val moon: Boolean = false,
    /** Fond : couleur (null = thème), motif, photo de la page floutée. */
    val bg: Long? = null,
    val pattern: CalPattern = CalPattern.None,
    val blurBg: Boolean = false,
) {
    /** Réglages personnels conservés quand on change de présentation. */
    fun keep(o: CalStyle) = copy(weekNums = o.weekNums, titleSize = o.titleSize, sunday = o.sunday, moon = o.moon)
}

class CalPreset(val name: String, val st: CalStyle)

private fun pr(n: String, l: CalLayout, p: Int, f: CalFont, b: Boolean) = CalPreset(n, CalStyle(l, p, f, b))

val CAL_PRESETS = listOf(
    pr("Classique", CalLayout.PhotoTop, 0, CalFont.Modern, true),
    pr("Grand angle", CalLayout.Full, 0, CalFont.Black, false),
    pr("Nuit étoilée", CalLayout.Full, 1, CalFont.Light, false),
    pr("Douceur", CalLayout.Arch, 2, CalFont.Script, true),
    pr("Herbier", CalLayout.Band, 3, CalFont.Elegant, true),
    pr("Bord de mer", CalLayout.Left, 4, CalFont.Modern, false),
    pr("Feuilles d'automne", CalLayout.Polaroid, 5, CalFont.Script, true),
    pr("Flocons", CalLayout.Circle, 6, CalFont.Light, false),
    pr("Noël", CalLayout.Frame, 7, CalFont.Book, true),
    pr("Carnet kraft", CalLayout.Stamp, 8, CalFont.Mono, true),
    pr("Pop", CalLayout.Collage, 9, CalFont.Black, false),
    pr("Graphique N&B", CalLayout.Magazine, 10, CalFont.Condensed, false),
    pr("Rétro", CalLayout.Polaroid, 11, CalFont.Book, false),
    pr("Lavande", CalLayout.Arch, 12, CalFont.Elegant, false),
    pr("Soleil", CalLayout.Circle, 13, CalFont.Black, true),
    pr("Agenda familial", CalLayout.Minimal, 0, CalFont.Modern, true),
    pr("Agenda nature", CalLayout.Minimal, 3, CalFont.Condensed, true),
    pr("Galerie", CalLayout.Frame, 10, CalFont.Light, false),
    pr("Magazine", CalLayout.Magazine, 9, CalFont.Black, false),
    pr("Album souvenirs", CalLayout.Collage, 2, CalFont.Script, true),
    pr("Côte à côte nuit", CalLayout.Left, 1, CalFont.Condensed, true),
    pr("Bandeau océan", CalLayout.Band, 4, CalFont.Light, true),
    pr("Timbre vintage", CalLayout.Stamp, 11, CalFont.Book, false),
    pr("Minimal blanc", CalLayout.PhotoTop, 10, CalFont.Light, false),
)

/** Réglages d'une page : photos (indices), mise en page imposée, recadrage. align : 0 haut, 1 centre, 2 bas. */
data class CalPage(
    val photos: List<Int> = emptyList(), val layout: CalLayout? = null, val fit: Boolean = false, val align: Int = 1,
    /** Légende sur la photo, filtre propre à la page (null = celui du thème). */
    val caption: String = "", val filter: CalFilter? = null,
    /** Cadrage libre par photo (indice global de la photo). */
    val focus: Map<Int, CalFocus> = emptyMap(),
) {
    /** Retire la photo [i] du projet : indices suivants décalés. */
    fun dropGlobal(i: Int) = copy(
        photos = photos.filter { it != i }.map { if (it > i) it - 1 else it },
        focus = focus.filterKeys { it != i }.mapKeys { (k, _) -> if (k > i) k - 1 else k },
    )
}

data class CalProj(
    val format: CalFormat = CalFormat.WallA4,
    val year: Int = defaultCalYear(),
    val start: Int = 1,
    val title: String = "",
    val st: CalStyle = CalStyle(),
    val preset: Int = 0,
    /** 0 aucun, 1 Belgique, 2 France. */
    val holidays: Int = 1,
    val events: String = "",
    /** Fêtes et repères : Saint-Valentin, fêtes des mères et pères, changement d'heure… */
    val feasts: Boolean = false,
    /** Vacances scolaires : une ligne « jj/mm/aaaa-jj/mm/aaaa Libellé ». */
    val vac: String = "",
    val cover: Boolean = true,
    val smart: Boolean = true,
    val pages: List<CalPage> = emptyList(),
) {
    fun page(i: Int) = pages.getOrNull(i) ?: CalPage()
    fun withPage(i: Int, n: Int, f: (CalPage) -> CalPage): CalProj {
        val l = MutableList(maxOf(n, pages.size)) { pages.getOrNull(it) ?: CalPage() }
        l[i] = f(l[i])
        return copy(pages = l)
    }
}

fun defaultCalYear(): Int = LocalDate.now().let { if (it.monthValue >= 9) it.year + 1 else it.year }

sealed class CalSlot {
    object Cover : CalSlot()
    data class Month(val y: Int, val m: Int) : CalSlot()
    object YearPage : CalSlot()
    data class Week(val monday: LocalDate) : CalSlot()
    data class Card(val i: Int) : CalSlot()
    object Back : CalSlot()
}

/** Photo analysée : date de prise, orientation, teinte, note de qualité. */
class CalPhoto(val uri: Uri, val taken: Long?, val wide: Boolean, val px: Int, val hue: Float, val sat: Float, val lum: Float, val score: Float) {
    val month: Int? get() = taken?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).monthValue }
}

// ===================== Calendrier =====================

object CalDates {
    val MONTHS = listOf("janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre")
    val DAYS = listOf("L", "M", "M", "J", "V", "S", "D")
    val DAYS_LONG = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")

    fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    fun easter(y: Int): LocalDate {
        val a = y % 19; val b = y / 100; val c = y % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3; val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4; val l = (32 + 2 * e + 2 * i - h - k) % 7; val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31; val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(y, month, day)
    }

    fun holidays(y: Int, country: Int): Map<LocalDate, String> {
        if (country == 0) return emptyMap()
        val e = easter(y)
        val m = linkedMapOf(
            LocalDate.of(y, 1, 1) to "Nouvel an",
            e.plusDays(1) to "Lundi de Pâques",
            LocalDate.of(y, 5, 1) to "Fête du travail",
            e.plusDays(39) to "Ascension",
            e.plusDays(50) to "Lundi de Pentecôte",
            LocalDate.of(y, 8, 15) to "Assomption",
            LocalDate.of(y, 11, 1) to "Toussaint",
            LocalDate.of(y, 11, 11) to (if (country == 1) "Armistice" else "Armistice 1918"),
            LocalDate.of(y, 12, 25) to "Noël",
        )
        if (country == 1) {
            m[e] = "Pâques"; m[e.plusDays(49)] = "Pentecôte"; m[LocalDate.of(y, 7, 21)] = "Fête nationale"
        } else {
            m[LocalDate.of(y, 5, 8)] = "Victoire 1945"; m[LocalDate.of(y, 7, 14)] = "Fête nationale"
        }
        return m
    }

    /**
     * « 14/02 Léa » : chaque année. « 14/02/1990 Léa » (année passée) : chaque année avec l'âge.
     * « 03/06/2027 Mariage » (année du calendrier ou après) : une seule fois.
     */
    fun events(text: String, years: IntRange, first: Int): Map<LocalDate, List<String>> {
        val re = Regex("""^\s*(\d{1,2})[/.\-](\d{1,2})(?:[/.\-](\d{2,4}))?\s+(.+)$""")
        val out = HashMap<LocalDate, MutableList<String>>()
        text.lines().forEach { l ->
            val g = re.find(l)?.groupValues ?: return@forEach
            val d = g[1].toInt(); val mo = g[2].toInt(); val t = g[4].trim()
            if (mo !in 1..12 || d !in 1..31) return@forEach
            val yr = g[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            val once = yr != null && yr >= first
            for (y in if (yr != null && once) yr..yr else years) {
                val date = runCatching { LocalDate.of(y, mo, d) }.getOrNull() ?: continue
                val age = if (yr != null && !once) y - yr else 0
                out.getOrPut(date) { mutableListOf() }.add(if (age > 0) "$t · $age ans" else t)
            }
        }
        return out
    }

    private fun nthSunday(y: Int, m: Int, n: Int): LocalDate {
        val f = LocalDate.of(y, m, 1)
        return f.plusDays(((7 - f.dayOfWeek.value) % 7 + (n - 1) * 7).toLong())
    }

    private fun lastSunday(y: Int, m: Int): LocalDate {
        val l = LocalDate.of(y, m, 1).plusMonths(1).minusDays(1)
        return l.minusDays((l.dayOfWeek.value % 7).toLong())
    }

    /** Fêtes non fériées et repères (règles Belgique, ou France si [country] = 2). */
    fun feasts(y: Int, country: Int): Map<LocalDate, String> {
        val e = easter(y)
        val fr = country == 2
        val mothers = if (fr) lastSunday(y, 5).let { if (it == e.plusDays(49)) it.plusDays(7) else it } else nthSunday(y, 5, 2)
        return linkedMapOf(
            LocalDate.of(y, 1, 6) to "Épiphanie",
            LocalDate.of(y, 2, 2) to "Chandeleur",
            LocalDate.of(y, 2, 14) to "Saint-Valentin",
            e.minusDays(47) to "Mardi gras",
            lastSunday(y, 3) to "Heure d'été",
            mothers to "Fête des mères",
            (if (fr) nthSunday(y, 6, 3) else nthSunday(y, 6, 2)) to "Fête des pères",
            LocalDate.of(y, 6, 21) to "Été",
            lastSunday(y, 10) to "Heure d'hiver",
            LocalDate.of(y, 10, 31) to "Halloween",
            LocalDate.of(y, 12, 6) to "Saint-Nicolas",
            LocalDate.of(y, 12, 31) to "Saint-Sylvestre",
        )
    }

    private const val SYN = 29.530588853
    private val REF = LocalDate.of(2000, 1, 6).toEpochDay() + 18.23 / 24.0
    private fun phase(x: Double) = (((x - REF) / SYN) % 1.0 + 1.0) % 1.0

    /** Phase de lune ce jour-là (approx. ±½ j) : 0 nouvelle, 1 1er quartier, 2 pleine, 3 dernier quartier. */
    fun moon(d: LocalDate): Int? {
        val a = phase(d.toEpochDay().toDouble()); val b = phase(d.toEpochDay() + 1.0)
        for (k in 0..3) {
            val t = k / 4.0
            if (if (b >= a) t >= a && t < b else t >= a || t < b) return k
        }
        return null
    }

    fun week(d: LocalDate) = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
}

object CalEngine {
    fun slots(p: CalProj): List<CalSlot> = when (p.format.kind) {
        CalKind.Month -> buildList<CalSlot> {
            if (p.cover) add(CalSlot.Cover)
            for (k in 0 until 12) {
                val mm = (p.start - 1 + k)
                add(CalSlot.Month(p.year + mm / 12, mm % 12 + 1))
            }
        }
        CalKind.Year -> listOf(CalSlot.YearPage)
        CalKind.Week -> buildList<CalSlot> {
            val first = LocalDate.of(p.year, p.start, 1)
            var mon = first.minusDays((first.dayOfWeek.value - 1).toLong())
            val end = first.plusYears(1)
            while (mon.isBefore(end)) { add(CalSlot.Week(mon)); mon = mon.plusDays(7) }
        }
        CalKind.Pocket -> List<CalSlot>(10) { CalSlot.Card(it) } + CalSlot.Back
    }

    fun label(s: CalSlot): String = when (s) {
        CalSlot.Cover -> "Couverture"
        is CalSlot.Month -> CalDates.MONTHS[s.m - 1].let { CalDates.cap(if (it.length <= 5) it else it.take(4) + ".") }
        CalSlot.YearPage -> "Année"
        is CalSlot.Week -> "S${CalDates.week(s.monday)}"
        is CalSlot.Card -> "Carte ${s.i + 1}"
        CalSlot.Back -> "Verso"
    }

    /** Mois associé à une page (pour l'assistant). */
    fun monthOf(s: CalSlot): Int? = when (s) {
        is CalSlot.Month -> s.m
        is CalSlot.Week -> s.monday.plusDays(3).monthValue
        else -> null
    }

    // ---------- Photos ----------

    fun analyze(ctx: Context, uri: Uri): CalPhoto? = runCatching {
        val cr = ctx.contentResolver
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return null
        val rot = CalImg.rotation(ctx, uri)
        val (w, h) = if (rot == 90 || rot == 270) o.outHeight to o.outWidth else o.outWidth to o.outHeight
        val taken = runCatching {
            cr.query(uri, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0).takeIf { it > 0 } else null
            }
        }.getOrNull() ?: runCatching {
            cr.openInputStream(uri)?.use { s ->
                ExifInterface(s).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let {
                    SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(it)?.time
                }
            }
        }.getOrNull()
        val t = CalImg.load(ctx, uri, 96, cache = false)
        var hs = 0.0; var hc = 0.0; var sSum = 0f; var l = 0f; var l2 = 0f; var n = 0
        if (t != null) {
            val px = IntArray(t.width * t.height); t.getPixels(px, 0, t.width, 0, 0, t.width, t.height)
            val hsv = FloatArray(3)
            for (c in px) {
                android.graphics.Color.colorToHSV(c, hsv)
                val y = (0.299f * android.graphics.Color.red(c) + 0.587f * android.graphics.Color.green(c) + 0.114f * android.graphics.Color.blue(c)) / 255f
                sSum += hsv[1]; l += y; l2 += y * y; n++
                if (hsv[1] > 0.15f && hsv[2] > 0.15f) {
                    val a = Math.toRadians(hsv[0].toDouble()); hs += sin(a) * hsv[1]; hc += cos(a) * hsv[1]
                }
            }
        }
        val nn = n.coerceAtLeast(1)
        val sat = sSum / nn; val lum = l / nn
        val std = sqrt((l2 / nn - lum * lum).coerceAtLeast(0f))
        var hue = Math.toDegrees(atan2(hs, hc)).toFloat(); if (hue < 0) hue += 360f
        val score = sat * 1.2f + std * 2f - abs(lum - 0.5f) * 0.8f + if (maxOf(w, h) >= 2000) 0.2f else 0f
        CalPhoto(uri, taken, w > h, maxOf(w, h), hue, sat, lum, score)
    }.getOrNull()

    // ---------- Rendu ----------

    private fun ctxOf(ctx: Context, p: CalProj, ph: List<CalPhoto>, max: Int, cache: Boolean, hits: MutableList<CalHit>? = null): CalDraw.Env {
        val hol = CalDates.holidays(p.year, p.holidays) + CalDates.holidays(p.year + 1, p.holidays)
        val loaded = HashMap<Int, Bitmap?>()
        val years = (p.year - 1)..(p.year + 1)
        val ev = HashMap<LocalDate, MutableList<String>>()
        if (p.feasts) years.forEach { y -> CalDates.feasts(y, p.holidays).forEach { (d, t) -> if (d !in hol) ev.getOrPut(d) { mutableListOf() }.add(t) } }
        CalDates.events(p.events, years, p.year).forEach { (d, l) -> ev.getOrPut(d) { mutableListOf() }.addAll(0, l) }
        var pal = CAL_PALS[p.st.pal.coerceIn(0, CAL_PALS.lastIndex)]
        p.st.bg?.let { pal = pal.withBg(it.toInt()) }
        p.st.accent?.let { pal = pal.withAccent(it.toInt()) }
        val blurred = HashMap<Int, Bitmap?>()
        lateinit var env: CalDraw.Env
        env = CalDraw.Env(p, pal, hol, ev,
            img = { i -> loaded.getOrPut(i) { ph.getOrNull(i)?.let { CalImg.load(ctx, it.uri, max, cache) } } },
            wide = { i -> ph.getOrNull(i)?.wide ?: true },
            count = ph.size,
            vac = CalVac.days(p.vac, years),
            blur = { i -> blurred.getOrPut(i) { env.img(i)?.let { CalImg.blur(it) } } },
            hits = hits,
        )
        return env
    }

    /** Aperçu d'une page, [px] = largeur du plus grand côté. */
    fun preview(ctx: Context, p: CalProj, ph: List<CalPhoto>, index: Int, px: Int): Bitmap? = previewHits(ctx, p, ph, index, px)?.first

    /** Aperçu et zones photo (mm) pour le cadrage au doigt. */
    fun previewHits(ctx: Context, p: CalProj, ph: List<CalPhoto>, index: Int, px: Int): Pair<Bitmap, List<CalHit>>? {
        val sl = slots(p); val s = sl.getOrNull(index) ?: return null
        val f = p.format
        val k = px / maxOf(f.w, f.h)
        val b = Bitmap.createBitmap((f.w * k).toInt().coerceAtLeast(1), (f.h * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.scale(k, k)
        val hits = mutableListOf<CalHit>()
        val env = ctxOf(ctx, p, ph, if (px > 500) 900 else 320, true, hits)
        CalDraw.page(c, f.w, f.h, env, s, p.page(index))
        return b to hits
    }

    /** Pages en JPEG au format réel (imprimeur), [dpi] inscrit dans le fichier. */
    suspend fun jpegs(ctx: Context, p: CalProj, ph: List<CalPhoto>, dpi: Int, onStep: (String) -> Unit, sink: suspend (String, ByteArray) -> Unit) {
        val f = p.format; val sl = slots(p)
        val k = dpi / 25.4f
        val bw = (f.w * k).toInt(); val bh = (f.h * k).toInt()
        val max = maxOf(bw, bh).coerceAtMost(3600)
        sl.indices.forEach { i ->
            onStep("Image ${i + 1}/${sl.size}…")
            val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val bytes = try {
                val c = Canvas(b); c.scale(k, k)
                CalDraw.page(c, f.w, f.h, ctxOf(ctx, p, ph, max, false), sl[i], p.page(i))
                java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
            } finally { b.recycle() }
            jfifDpi(bytes, dpi)
            val lab = label(sl[i]).replace(Regex("[^A-Za-z0-9À-ÿ]+"), "")
            sink("%02d-%s".format(i + 1, lab), bytes)
        }
    }

    /** Densité JFIF (points par pouce) pour que l'imprimeur lise la bonne taille. */
    private fun jfifDpi(b: ByteArray, dpi: Int) {
        if (b.size < 18 || b[2] != 0xFF.toByte() || b[3] != 0xE0.toByte() || String(b, 6, 4, Charsets.US_ASCII) != "JFIF") return
        b[13] = 1
        b[14] = (dpi shr 8).toByte(); b[15] = dpi.toByte(); b[16] = (dpi shr 8).toByte(); b[17] = dpi.toByte()
    }

    /**
     * PDF du calendrier. [sheets] : planches A4 (petits formats imposés, A3 réduit) ; sinon format réel.
     */
    fun pdf(ctx: Context, p: CalProj, ph: List<CalPhoto>, sheets: Boolean, onStep: (String) -> Unit): File {
        val f = p.format; val sl = slots(p)
        val max = when { f.w * f.h > 60000 -> 2600; f.w * f.h > 30000 -> 2000; f.kind == CalKind.Pocket -> 900; else -> 1400 }
        val pt = 72f / 25.4f
        val doc = PdfDocument()
        var n = 0
        fun draw(c: Canvas, i: Int) {
            val env = ctxOf(ctx, p, ph, max, false)
            CalDraw.page(c, f.w, f.h, env, sl[i], p.page(i))
        }
        try {
            if (sheets && f.imposed) {
                val groups: List<List<Int>> = if (f.kind == CalKind.Pocket) {
                    listOf((0 until 10).toList(), List(10) { 10 })
                } else sl.indices.chunked(f.cols * f.rows)
                groups.forEachIndexed { gi, g ->
                    onStep("Feuille ${gi + 1}/${groups.size}…")
                    val page = doc.startPage(PdfDocument.PageInfo.Builder((210 * pt).toInt(), (297 * pt).toInt(), ++n).create())
                    val c = page.canvas; c.scale(pt, pt)
                    val cw = 210f / f.cols; val ch = 297f / f.rows
                    g.forEachIndexed { k, i ->
                        val col = k % f.cols; val row = k / f.cols
                        val cell = RectF(col * cw, row * ch, (col + 1) * cw, (row + 1) * ch)
                        val rotate = (f.w > f.h) != (cw > ch)
                        val pw = if (rotate) f.h else f.w; val phh = if (rotate) f.w else f.h
                        val s = minOf(1f, cw / pw, ch / phh)
                        val x0 = cell.centerX() - pw * s / 2; val y0 = cell.centerY() - phh * s / 2
                        c.save()
                        c.translate(x0, y0); c.scale(s, s)
                        if (rotate) { c.translate(f.h, 0f); c.rotate(90f) }
                        c.clipRect(0f, 0f, f.w, f.h)
                        draw(c, i)
                        c.restore()
                        CalDraw.cutMarks(c, RectF(x0, y0, x0 + pw * s, y0 + phh * s))
                    }
                    doc.finishPage(page)
                }
            } else {
                val fitA4 = sheets && (f.w > 297.5f || f.h > 297.5f)
                sl.indices.forEach { i ->
                    onStep("Page ${i + 1}/${sl.size}…")
                    val (sw, sh) = if (fitA4) (if (f.land) 297f to 210f else 210f to 297f) else f.w to f.h
                    val page = doc.startPage(PdfDocument.PageInfo.Builder((sw * pt).toInt(), (sh * pt).toInt(), ++n).create())
                    val c = page.canvas; c.scale(pt, pt)
                    if (fitA4) { val s = minOf(sw / f.w, sh / f.h); c.translate((sw - f.w * s) / 2, (sh - f.h * s) / 2); c.scale(s, s) }
                    draw(c, i)
                    doc.finishPage(page)
                }
            }
            val dir = File(ctx.cacheDir, "calendrier").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val out = File(dir, "Calendrier-${p.year}-${f.name}.pdf")
            out.outputStream().use { doc.writeTo(it) }
            return out
        } finally { doc.close() }
    }
}

// ===================== Images =====================

object CalImg {
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun rotation(ctx: Context, uri: Uri): Int = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { s ->
            when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
                else -> 0
            }
        } ?: 0
    }.getOrDefault(0)

    /** Flou fort et léger : réduction extrême puis agrandissements lissés. */
    fun blur(b: Bitmap): Bitmap {
        val k = 20f / maxOf(b.width, b.height)
        val t = Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
        val m = Bitmap.createScaledBitmap(t, t.width * 4, t.height * 4, true)
        return Bitmap.createScaledBitmap(m, t.width * 18, t.height * 18, true)
    }

    fun load(ctx: Context, uri: Uri, max: Int, cache: Boolean = true): Bitmap? {
        val key = "$uri@$max"
        if (cache) this.cache.get(key)?.let { return it }
        val b = runCatching {
            val cr = ctx.contentResolver
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1
            while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2
            val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
                ?: return@runCatching null
            val rot = rotation(ctx, uri)
            val k = minOf(1f, max.toFloat() / maxOf(raw.width, raw.height))
            if (rot == 0 && k >= 0.999f) raw else {
                val mx = Matrix().apply { postScale(k, k); postRotate(rot.toFloat()) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, mx, true)
            }
        }.getOrNull()
        if (cache && b != null) this.cache.put(key, b)
        return b
    }
}

// ===================== Dessin (unités : mm) =====================

object CalDraw {
    class Env(
        val p: CalProj, val pal: CalPal, val hol: Map<LocalDate, String>, val ev: Map<LocalDate, List<String>>,
        val img: (Int) -> Bitmap?, val wide: (Int) -> Boolean, val count: Int,
        val vac: Map<LocalDate, String> = emptyMap(),
        val blur: (Int) -> Bitmap? = { null },
        val hits: MutableList<CalHit>? = null,
    )

    private fun paint(color: Int, size: Float, face: Typeface? = null, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            this.color = color; textSize = size; typeface = face; textAlign = align
        }

    private fun fit(p: Paint, s: String, maxW: Float): String {
        if (maxW <= 0f || p.measureText(s) <= maxW) return s
        var t = s
        while (t.length > 1 && p.measureText("$t…") > maxW) t = t.dropLast(1)
        return "$t…"
    }

    /** Texte réduit si trop large. */
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface?, align: Paint.Align, maxW: Float) {
        val p = paint(color, size, face, align)
        val w = p.measureText(s)
        if (maxW > 0 && w > maxW) p.textSize = size * maxW / w
        c.drawText(s, x, y, p)
    }

    private fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

    fun cutMarks(c: Canvas, r: RectF) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF999999.toInt(); strokeWidth = 0.15f }
        val g = 1f; val l = 3f
        listOf(r.left, r.right).forEach { x ->
            listOf(r.top, r.bottom).forEach { y ->
                val dx = if (x == r.left) -1 else 1; val dy = if (y == r.top) -1 else 1
                c.drawLine(x + dx * g, y, x + dx * (g + l), y, p)
                c.drawLine(x, y + dy * g, x, y + dy * (g + l), p)
            }
        }
    }

    // ---------- Photos ----------

    enum class Shape { Rect, Round, Circle, Arch }

    private fun clipPath(r: RectF, shape: Shape, rad: Float): Path = Path().apply {
        when (shape) {
            Shape.Rect -> addRect(r, Path.Direction.CW)
            Shape.Round -> addRoundRect(r, rad, rad, Path.Direction.CW)
            Shape.Circle -> addOval(r, Path.Direction.CW)
            Shape.Arch -> {
                val ry = minOf(r.width() / 2, r.height() / 2)
                moveTo(r.left, r.bottom)
                lineTo(r.left, r.top + ry)
                arcTo(RectF(r.left, r.top, r.right, r.top + 2 * ry), 180f, 180f, false)
                lineTo(r.right, r.bottom)
                close()
            }
        }
    }

    fun photo(c: Canvas, e: Env, b: Bitmap?, r: RectF, cfg: CalPage, shape: Shape = Shape.Rect, rad: Float = 0f, idx: Int = -1) {
        c.save()
        c.clipPath(clipPath(r, shape, rad))
        if (b == null) {
            c.drawRect(r, Paint().apply { color = e.pal.line })
            val s = minOf(r.width(), r.height()) * 0.12f
            text(c, "Photo", r.centerX(), r.centerY() + s * 0.35f, s, alpha(e.pal.ink, 110), null, Paint.Align.CENTER, r.width() * 0.8f)
        } else {
            val bw = b.width.toFloat(); val bh = b.height.toFloat()
            val pnt = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            (cfg.filter ?: e.p.st.filter).matrix()?.let { pnt.colorFilter = ColorMatrixColorFilter(it) }
            if (cfg.fit) {
                c.drawRect(r, Paint().apply { color = e.pal.line })
                val s = minOf(r.width() / bw, r.height() / bh)
                val dw = bw * s; val dh = bh * s
                c.drawBitmap(b, null, RectF(r.centerX() - dw / 2, r.centerY() - dh / 2, r.centerX() + dw / 2, r.centerY() + dh / 2), pnt)
            } else {
                val fo = cfg.focus[idx]
                val s = maxOf(r.width() / bw, r.height() / bh) * (fo?.zoom ?: 1f).coerceIn(1f, 4f)
                val sw = r.width() / s; val sh = r.height() / s
                val sx = (bw - sw) * (fo?.x ?: 0.5f).coerceIn(0f, 1f)
                val sy = (bh - sh) * (fo?.y ?: (cfg.align.coerceIn(0, 2) / 2f)).coerceIn(0f, 1f)
                if (idx >= 0) e.hits?.add(CalHit(idx, RectF(r), bw * s, bh * s))
                c.drawBitmap(b, Rect(sx.toInt(), sy.toInt(), (sx + sw).toInt(), (sy + sh).toInt()), r, pnt)
            }
        }
        c.restore()
    }

    /** Découpe une zone pour n photos. */
    fun split(r: RectF, n: Int, gap: Float): List<RectF> {
        val wide = r.width() >= r.height()
        fun cols(k: Int, rr: RectF) = List(k) { i ->
            val w = (rr.width() - gap * (k - 1)) / k
            RectF(rr.left + i * (w + gap), rr.top, rr.left + i * (w + gap) + w, rr.bottom)
        }
        fun rows(k: Int, rr: RectF) = List(k) { i ->
            val h = (rr.height() - gap * (k - 1)) / k
            RectF(rr.left, rr.top + i * (h + gap), rr.right, rr.top + i * (h + gap) + h)
        }
        return when {
            n <= 1 -> listOf(r)
            n == 2 -> if (wide) cols(2, r) else rows(2, r)
            n == 3 -> if (wide) {
                val big = RectF(r.left, r.top, r.left + (r.width() - gap) * 0.6f, r.bottom)
                listOf(big) + rows(2, RectF(big.right + gap, r.top, r.right, r.bottom))
            } else {
                val big = RectF(r.left, r.top, r.right, r.top + (r.height() - gap) * 0.6f)
                listOf(big) + cols(2, RectF(r.left, big.bottom + gap, r.right, r.bottom))
            }
            n == 4 -> rows(2, r).flatMap { cols(2, it) }
            else -> {
                val k = minOf(n, 6)
                if (r.width() > r.height() * 3 || r.height() > r.width() * 3) (if (wide) cols(k, r) else rows(k, r))
                else (if (wide) rows(2, r).flatMap { cols((k + 1) / 2, it) } else cols(2, r).flatMap { rows((k + 1) / 2, it) }).take(k)
            }
        }
    }

    private fun photos(c: Canvas, e: Env, cfg: CalPage, r: RectF, gap: Float, shape: Shape, rad: Float) {
        val ids = cfg.photos.take(6)
        if (ids.isEmpty()) photo(c, e, null, r, cfg, shape, rad)
        else split(r, ids.size, gap).zip(ids).forEach { (rr, i) -> photo(c, e, e.img(i), rr, cfg, if (ids.size > 1 && shape == Shape.Circle) Shape.Round else shape, rad, i) }
        if (cfg.caption.isNotBlank()) caption(c, e, r, cfg.caption.trim(), shape == Shape.Circle || shape == Shape.Arch)
    }

    /** Légende dans une pastille : en haut à gauche, ou en bas au centre (médaillon, arche). */
    private fun caption(c: Canvas, e: Env, r: RectF, t: String, bottom: Boolean) {
        val s = minOf(r.height() * 0.06f, r.width() * 0.05f).coerceAtLeast(1.4f)
        val p = paint(android.graphics.Color.WHITE, s, e.p.st.font.face(false), Paint.Align.LEFT)
        val pad = s * 0.55f; val m = s * 0.7f
        val txt = fit(p, t, r.width() * (if (bottom) 0.6f else 0.88f) - 2 * pad)
        val tw = p.measureText(txt); val bh = s * 1.55f
        val box = if (bottom) RectF(r.centerX() - tw / 2 - pad, r.bottom - m - bh, r.centerX() + tw / 2 + pad, r.bottom - m)
            else RectF(r.left + m, r.top + m, r.left + m + tw + 2 * pad, r.top + m + bh)
        c.drawRoundRect(box, bh / 2, bh / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8C000000.toInt() })
        c.drawText(txt, box.left + pad, box.bottom - bh * 0.3f, p)
    }

    private fun tk(e: Env) = listOf(0.8f, 1f, 1.25f)[e.p.st.titleSize.coerceIn(0, 2)]

    /** Pictogramme de lune : plein = nouvelle, vide = pleine, demi = quartiers. */
    private fun moonIcon(c: Canvas, x: Float, y: Float, r: Float, k: Int, ink: Int) {
        val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = r * 0.2f; color = ink }
        val fl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        val o = RectF(x - r, y - r, x + r, y + r)
        when (k) {
            0 -> c.drawCircle(x, y, r, fl)
            2 -> c.drawCircle(x, y, r, st)
            1 -> { c.drawCircle(x, y, r, st); c.drawArc(o, 90f, 180f, true, fl) }
            else -> { c.drawCircle(x, y, r, st); c.drawArc(o, -90f, 180f, true, fl) }
        }
    }

    /** Mise en page effective : collage si plusieurs photos, côte à côte si l'orientation ne colle pas. */
    fun effective(e: Env, cfg: CalPage, land: Boolean): CalLayout {
        val l = cfg.layout ?: e.p.st.layout
        if (!e.p.smart) return l
        if (cfg.photos.size > 1 && l.single) return CalLayout.Collage
        if (cfg.photos.size == 1) {
            val w = e.wide(cfg.photos[0])
            if (land && !w && (l == CalLayout.Full || l == CalLayout.Magazine)) return CalLayout.Left
            if (!land && w && l == CalLayout.Left) return CalLayout.PhotoTop
        }
        return l
    }

    // ---------- Pages ----------

    fun page(c: Canvas, w: Float, h: Float, e: Env, s: CalSlot, cfg: CalPage) {
        c.drawRect(0f, 0f, w, h, Paint().apply { color = e.pal.bg })
        background(c, w, h, e, cfg)
        when (s) {
            CalSlot.Cover -> cover(c, w, h, e, cfg)
            is CalSlot.Month -> month(c, w, h, e, s.y, s.m, cfg)
            CalSlot.YearPage -> yearPage(c, w, h, e, cfg)
            is CalSlot.Week -> week(c, w, h, e, s.monday, cfg)
            is CalSlot.Card -> card(c, w, h, e, cfg)
            CalSlot.Back -> back(c, w, h, e)
        }
    }

    /** Fond : photo de la page floutée, puis motif. */
    private fun background(c: Canvas, w: Float, h: Float, e: Env, cfg: CalPage) {
        val st = e.p.st
        if (st.blurBg) cfg.photos.firstOrNull()?.let { e.blur(it) }?.let { b ->
            val s = maxOf(w / b.width, h / b.height)
            val dw = b.width * s; val dh = b.height * s
            c.drawBitmap(b, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            c.drawRect(0f, 0f, w, h, Paint().apply { color = alpha(e.pal.bg, 150) })
        }
        if (st.pattern == CalPattern.None) return
        val col = alpha(e.pal.accent, 40)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; style = Paint.Style.STROKE; strokeWidth = minOf(w, h) / 300f }
        val step = minOf(w, h) / 22f
        when (st.pattern) {
            CalPattern.Dots -> { var y = step / 2; while (y < h) { var x = step / 2; while (x < w) { c.drawCircle(x, y, step * 0.08f, fill); x += step }; y += step } }
            CalPattern.Polka -> {
                var y = step / 2; var row = 0
                while (y < h + step) { var x = if (row % 2 == 0) step / 2 else step * 1.5f; while (x < w + step) { c.drawCircle(x, y, step * 0.22f, fill); x += step * 2 }; y += step; row++ }
            }
            CalPattern.Stripes -> {
                stroke.strokeWidth = step * 0.22f
                var x = -h; while (x < w) { c.drawLine(x, h, x + h, 0f, stroke); x += step }
            }
            CalPattern.Grid -> {
                val g = step * 0.6f
                var x = 0f; while (x < w) { c.drawLine(x, 0f, x, h, stroke); x += g }
                var y = 0f; while (y < h) { c.drawLine(0f, y, w, y, stroke); y += g }
            }
            CalPattern.Chevron -> {
                stroke.strokeWidth = step * 0.12f
                var y = 0f
                while (y < h + step) {
                    val pa = Path(); var x = 0f; pa.moveTo(0f, y)
                    while (x < w) { pa.lineTo(x + step / 2, y - step * 0.35f); pa.lineTo(x + step, y); x += step }
                    c.drawPath(pa, stroke); y += step
                }
            }
            CalPattern.Waves -> {
                stroke.strokeWidth = step * 0.1f
                var y = step / 2
                while (y < h + step) {
                    val pa = Path(); pa.moveTo(0f, y); var x = 0f
                    while (x < w) { pa.quadTo(x + step / 2, y - step * 0.3f, x + step, y); pa.quadTo(x + step * 1.5f, y + step * 0.3f, x + step * 2, y); x += step * 2 }
                    c.drawPath(pa, stroke); y += step
                }
            }
            CalPattern.Confetti -> {
                val rnd = java.util.Random(7L)
                val cols = listOf(e.pal.accent, e.pal.holiday, e.pal.weekend)
                repeat((w * h / (step * step) * 0.7f).toInt()) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(cols[rnd.nextInt(3)], 60) }
                    val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h; val r = step * (0.08f + rnd.nextFloat() * 0.12f)
                    if (rnd.nextBoolean()) c.drawCircle(x, y, r, p)
                    else { c.save(); c.rotate(rnd.nextFloat() * 180f, x, y); c.drawRect(x - r * 1.6f, y - r * 0.5f, x + r * 1.6f, y + r * 0.5f, p); c.restore() }
                }
            }
            CalPattern.None -> {}
        }
    }

    /** Bandeau de vacances sous la case (libellé au début de chaque tronçon). */
    private fun vacBand(c: Canvas, e: Env, date: LocalDate, col: Int, cx: Float, cy: Float, cw: Float, ch: Float) {
        val lab = e.vac[date] ?: return
        val bh = minOf(ch * 0.16f, cw * 0.2f)
        val r = RectF(cx, cy + ch - bh, cx + cw, cy + ch)
        c.drawRect(r, Paint().apply { color = alpha(e.pal.accent, 70) })
        val prev = e.vac[date.minusDays(1)]
        if (prev != lab || col == 0) {
            var run = 1
            while (col + run < 7 && e.vac[date.plusDays(run.toLong())] == lab) run++
            val p = paint(e.pal.ink, bh * 0.72f, e.p.st.font.face(false))
            c.drawText(fit(p, lab, cw * run - bh * 0.6f), cx + bh * 0.3f, r.bottom - bh * 0.24f, p)
        }
    }

    /** Zone photo A et zone texte R selon l'orientation de la page. */
    private fun areas(w: Float, h: Float, mg: Float, land: Boolean, split: Float = 0.55f): Pair<RectF, RectF> =
        if (land) RectF(mg, mg, w * split - mg * 0.5f, h - mg) to RectF(w * split + mg * 0.5f, mg, w - mg, h - mg)
        else RectF(mg, mg, w - mg, h * split) to RectF(mg, h * split + mg * 0.6f, w - mg, h - mg)

    private fun shaped(c: Canvas, e: Env, cfg: CalPage, l: CalLayout, a: RectF, mg: Float) {
        when (l) {
            CalLayout.Polaroid -> {
                val ar = 0.84f
                val fh = minOf(a.height(), a.width() / ar); val fw = fh * ar
                val fr = RectF(a.centerX() - fw / 2, a.centerY() - fh / 2, a.centerX() + fw / 2, a.centerY() + fh / 2)
                val b = fw * 0.06f
                c.save(); c.rotate(-2.5f, fr.centerX(), fr.centerY())
                c.drawRect(RectF(fr.left + 0.8f, fr.top + 1.2f, fr.right + 0.8f, fr.bottom + 1.2f), Paint().apply { color = 0x33000000 })
                c.drawRect(fr, Paint().apply { color = android.graphics.Color.WHITE })
                photos(c, e, cfg, RectF(fr.left + b, fr.top + b, fr.right - b, fr.top + b + (fw - 2 * b)), mg * 0.2f, Shape.Rect, 0f)
                c.restore()
            }
            CalLayout.Circle -> {
                val d = minOf(a.width(), a.height()) * 0.94f
                val r = RectF(a.centerX() - d / 2, a.centerY() - d / 2, a.centerX() + d / 2, a.centerY() + d / 2)
                photos(c, e, cfg, r, mg * 0.2f, Shape.Circle, 0f)
                c.drawOval(RectF(r.left - d * 0.02f, r.top - d * 0.02f, r.right + d * 0.02f, r.bottom + d * 0.02f),
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d * 0.012f; color = e.pal.accent })
            }
            CalLayout.Arch -> {
                val aw = minOf(a.width(), a.height() * 0.85f)
                photos(c, e, cfg, RectF(a.centerX() - aw / 2, a.top, a.centerX() + aw / 2, a.bottom), mg * 0.2f, Shape.Arch, 0f)
            }
            CalLayout.Stamp -> {
                val ar = 0.8f
                val sh = minOf(a.height(), a.width() / ar) * 0.94f; val sw = sh * ar
                val fr = RectF(a.centerX() - sw / 2, a.centerY() - sh / 2, a.centerX() + sw / 2, a.centerY() + sh / 2)
                c.save(); c.rotate(2f, fr.centerX(), fr.centerY())
                c.drawRect(fr, Paint().apply { color = android.graphics.Color.WHITE })
                val hole = sw * 0.025f; val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = e.pal.bg }
                var x = fr.left; while (x <= fr.right + 0.01f) { c.drawCircle(x, fr.top, hole, bg); c.drawCircle(x, fr.bottom, hole, bg); x += hole * 3f }
                var y = fr.top; while (y <= fr.bottom + 0.01f) { c.drawCircle(fr.left, y, hole, bg); c.drawCircle(fr.right, y, hole, bg); y += hole * 3f }
                val b = sw * 0.07f
                photos(c, e, cfg, RectF(fr.left + b, fr.top + b, fr.right - b, fr.bottom - b), mg * 0.2f, Shape.Rect, 0f)
                c.restore()
            }
            CalLayout.Collage -> photos(c, e, cfg, a, mg * 0.35f, Shape.Round, mg * 0.25f)
            else -> photos(c, e, cfg, a, mg * 0.25f, Shape.Round, mg * 0.3f)
        }
    }

    /** « Janvier 2027 » : mois en grand, année en couleur d'accent. */
    private fun monthTitle(c: Canvas, e: Env, name: String, year: Int?, x: Float, base: Float, size: Float, maxW: Float, ink: Int, accent: Int, align: Paint.Align = Paint.Align.LEFT) {
        val f = e.p.st.font
        val p1 = paint(ink, size, f.face(), Paint.Align.LEFT)
        val p2 = paint(accent, size * 0.62f, f.face(false), Paint.Align.LEFT)
        val ys = year?.let { "  $it" } ?: ""
        var tw = p1.measureText(name) + p2.measureText(ys)
        if (tw > maxW && maxW > 0) { val k = maxW / tw; p1.textSize *= k; p2.textSize *= k; tw = maxW }
        val x0 = when (align) { Paint.Align.CENTER -> x - tw / 2; Paint.Align.RIGHT -> x - tw; else -> x }
        c.drawText(name, x0, base, p1)
        if (ys.isNotEmpty()) c.drawText(ys, x0 + p1.measureText(name), base, p2)
    }

    private fun titleAndGrid(c: Canvas, e: Env, r: RectF, y: Int, m: Int, ink: Int = e.pal.ink, align: Paint.Align = Paint.Align.LEFT) {
        val ts = minOf(r.height() * 0.13f, r.width() * 0.1f) * tk(e)
        val base = r.top + ts
        val x = when (align) { Paint.Align.CENTER -> r.centerX(); Paint.Align.RIGHT -> r.right; else -> r.left }
        monthTitle(c, e, CalDates.cap(CalDates.MONTHS[m - 1]), y, x, base, ts, r.width(), ink, e.pal.accent, align)
        grid(c, e, RectF(r.left, base + ts * 0.45f, r.right, r.bottom), y, m, ink)
    }

    private fun month(c: Canvas, w: Float, h: Float, e: Env, y: Int, m: Int, cfg: CalPage) {
        val land = w > h * 1.15f
        val mg = minOf(w, h) * 0.055f
        val pal = e.pal
        when (val l = effective(e, cfg, land)) {
            CalLayout.PhotoTop -> {
                val a = if (land) RectF(0f, 0f, w * 0.5f, h) else RectF(0f, 0f, w, h * 0.56f)
                photos(c, e, cfg, a, mg * 0.2f, Shape.Rect, 0f)
                val r = if (land) RectF(w * 0.5f + mg, mg, w - mg, h - mg) else RectF(mg, a.bottom + mg * 0.6f, w - mg, h - mg)
                titleAndGrid(c, e, r, y, m)
            }
            CalLayout.Left -> {
                val split = if (land) 0.5f else 0.45f
                photos(c, e, cfg, RectF(0f, 0f, w * split, h), mg * 0.2f, Shape.Rect, 0f)
                titleAndGrid(c, e, RectF(w * split + mg, mg, w - mg, h - mg), y, m)
            }
            CalLayout.Full -> {
                photos(c, e, cfg, RectF(0f, 0f, w, h), 0.6f, Shape.Rect, 0f)
                val band = if (land) RectF(w * 0.5f, 0f, w, h) else RectF(0f, h * 0.52f, w, h)
                c.drawRect(band, Paint().apply { color = alpha(pal.bg, 222) })
                titleAndGrid(c, e, RectF(band.left + mg, band.top + mg * 0.8f, band.right - mg, band.bottom - mg), y, m)
            }
            CalLayout.Minimal -> {
                val ss = minOf(w, h) * 0.3f
                val pr = RectF(w - mg - ss, mg, w - mg, mg + ss)
                if (cfg.photos.isNotEmpty()) photos(c, e, cfg, pr, mg * 0.15f, Shape.Round, mg * 0.3f)
                val ts = ss * 0.3f * tk(e)
                text(c, "%02d".format(m), mg, mg + ts * 1.1f, ts * 1.3f, pal.accent, e.p.st.font.face(), Paint.Align.LEFT, pr.left - 2 * mg)
                monthTitle(c, e, CalDates.cap(CalDates.MONTHS[m - 1]), y, mg, mg + ss * 0.85f, ts * 0.9f, pr.left - 2 * mg, pal.ink, pal.weekend)
                grid(c, e, RectF(mg, mg + ss + mg * 0.6f, w - mg, h - mg), y, m, pal.ink)
            }
            CalLayout.Frame -> {
                c.drawRect(0f, 0f, w, h, Paint().apply { color = pal.accent })
                val pr = if (land) RectF(mg, mg, w * 0.52f, h - mg) else RectF(mg, mg, w - mg, h * 0.58f)
                c.drawRect(RectF(pr.left - 1.2f, pr.top - 1.2f, pr.right + 1.2f, pr.bottom + 1.2f), Paint().apply { color = android.graphics.Color.WHITE })
                photos(c, e, cfg, pr, 1.2f, Shape.Rect, 0f)
                val ts = minOf(w, h) * 0.075f * tk(e)
                val sh = paint(0x66000000, ts, e.p.st.font.face())
                c.drawText(CalDates.cap(CalDates.MONTHS[m - 1]), pr.left + mg * 0.6f + 0.4f, pr.bottom - mg * 0.6f + 0.4f, sh)
                text(c, CalDates.cap(CalDates.MONTHS[m - 1]), pr.left + mg * 0.6f, pr.bottom - mg * 0.6f, ts, android.graphics.Color.WHITE, e.p.st.font.face(), Paint.Align.LEFT, pr.width() - mg)
                val card = if (land) RectF(pr.right + mg, mg, w - mg, h - mg) else RectF(mg, pr.bottom + mg, w - mg, h - mg)
                c.drawRoundRect(card, mg * 0.4f, mg * 0.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.bg })
                val inner = RectF(card.left + mg * 0.6f, card.top + mg * 0.5f, card.right - mg * 0.6f, card.bottom - mg * 0.5f)
                val ys = inner.height() * 0.1f
                text(c, "$y", inner.right, inner.top + ys, ys, pal.accent, e.p.st.font.face(false), Paint.Align.RIGHT, 0f)
                grid(c, e, RectF(inner.left, inner.top + ys * 1.5f, inner.right, inner.bottom), y, m, pal.ink)
            }
            CalLayout.Magazine -> {
                val pr = if (land) RectF(0f, 0f, w * 0.62f, h) else RectF(0f, 0f, w, h * 0.7f)
                photos(c, e, cfg, pr, 0.6f, Shape.Rect, 0f)
                val gp = Paint().apply { shader = LinearGradient(0f, pr.bottom - pr.height() * 0.4f, 0f, pr.bottom, 0x00000000, 0x99000000.toInt(), Shader.TileMode.CLAMP) }
                c.drawRect(RectF(pr.left, pr.bottom - pr.height() * 0.4f, pr.right, pr.bottom), gp)
                val ts = minOf(w, h) * 0.12f * tk(e)
                text(c, "$y", pr.left + mg, pr.bottom - mg - ts * 1.05f, ts * 0.35f, alpha(android.graphics.Color.WHITE, 220), e.p.st.font.face(false), Paint.Align.LEFT, 0f)
                text(c, CalDates.MONTHS[m - 1].uppercase(), pr.left + mg, pr.bottom - mg, ts, android.graphics.Color.WHITE, e.p.st.font.face(), Paint.Align.LEFT, pr.width() - 2 * mg)
                val r = if (land) RectF(pr.right + mg, mg, w - mg, h - mg) else RectF(mg, pr.bottom + mg * 0.5f, w - mg, h - mg * 0.7f)
                grid(c, e, r, y, m, pal.ink)
            }
            CalLayout.Band -> {
                val (a, r) = areas(w, h, mg, land, 0.42f)
                photos(c, e, cfg, a, mg * 0.25f, Shape.Round, mg * 0.4f)
                titleAndGrid(c, e, r, y, m, align = if (land) Paint.Align.LEFT else Paint.Align.CENTER)
            }
            else -> {
                val (a, r) = areas(w, h, mg, land, if (l == CalLayout.Collage) 0.58f else 0.55f)
                shaped(c, e, cfg, l, a, mg)
                titleAndGrid(c, e, r, y, m, align = if (!land && (l == CalLayout.Circle || l == CalLayout.Arch)) Paint.Align.CENTER else Paint.Align.LEFT)
            }
        }
    }

    /** Grille mensuelle : cases (avec notes) ou chiffres seuls. */
    fun grid(c: Canvas, e: Env, r: RectF, y: Int, m: Int, ink: Int) {
        val pal = e.pal; val st = e.p.st
        val first = LocalDate.of(y, m, 1)
        val ws = if (st.sunday) 6 else 0
        val off = (first.dayOfWeek.value - 1 - ws + 7) % 7
        val len = first.lengthOfMonth()
        val rows = (off + len + 6) / 7
        val wnw = if (st.weekNums) r.width() * 0.06f else 0f
        val cw = (r.width() - wnw) / 7
        val head = minOf(r.height() * 0.09f, cw * 0.5f)
        val ch = (r.height() - head) / rows
        val face = st.font.face(false)
        val bold = st.font.face(true)
        val weekendInk = pal.weekend
        for (i in 0 until 7) {
            val dw = (i + ws) % 7
            text(c, DAYS[dw], r.left + wnw + i * cw + cw / 2, r.top + head * 0.72f, head * 0.62f, if (dw >= 5) weekendInk else pal.accent, bold, Paint.Align.CENTER, cw)
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.line; style = Paint.Style.STROKE; strokeWidth = maxOf(0.18f, minOf(cw, ch) * 0.012f) }
        if (st.weekNums) for (row in 0 until rows) {
            val mon = first.minusDays(off.toLong()).plusDays(row * 7L + if (st.sunday) 1 else 0)
            text(c, "${CalDates.week(mon)}", r.left + wnw * 0.5f, r.top + head + row * ch + minOf(ch, cw) * 0.3f, minOf(ch, wnw) * 0.42f, weekendInk, face, Paint.Align.CENTER, wnw)
        }
        for (d in 1..len) {
            val idx = off + d - 1; val col = idx % 7; val row = idx / 7
            val we = (col + ws) % 7 >= 5
            val cx = r.left + wnw + col * cw; val cy = r.top + head + row * ch
            val date = LocalDate.of(y, m, d)
            val hol = e.hol[date]
            val ev = e.ev[date]
            val color = when { hol != null -> pal.holiday; we -> weekendInk; else -> ink }
            vacBand(c, e, date, col, cx, cy, cw, ch)
            if (st.moon) CalDates.moon(date)?.let { k ->
                val mr = minOf(cw, ch) * (if (st.boxes) 0.075f else 0.06f)
                moonIcon(c, cx + cw - mr * 2.2f, cy + mr * 2.2f, mr, k, alpha(ink, 170))
            }
            val note = listOfNotNull(hol) + ev.orEmpty()
            if (st.boxes) {
                val cell = RectF(cx, cy, cx + cw, cy + ch)
                if (we || hol != null) c.drawRect(cell, Paint().apply { this.color = alpha(if (hol != null) pal.holiday else pal.weekend, 20) })
                c.drawRect(cell, line)
                val ns = minOf(ch * 0.3f, cw * 0.3f)
                text(c, "$d", cx + cw * 0.08f, cy + ns * 1.1f, ns, color, bold, Paint.Align.LEFT, 0f)
                val es = minOf(ch * 0.14f, cw * 0.13f)
                note.take(((ch - ns * 1.4f) / (es * 1.2f)).toInt().coerceAtLeast(0)).forEachIndexed { k, t ->
                    val pp = paint(if (k == 0 && hol != null) pal.holiday else pal.accent, es, face)
                    c.drawText(fit(pp, t, cw * 0.88f), cx + cw * 0.06f, cy + ns * 1.4f + es * (k + 1) * 1.1f, pp)
                }
            } else {
                val ns = minOf(ch * 0.42f, cw * 0.42f)
                val base = cy + ch * 0.5f + ns * 0.35f - (if (note.isNotEmpty()) ns * 0.2f else 0f)
                text(c, "$d", cx + cw / 2, base, ns, color, if (hol != null || ev != null) bold else face, Paint.Align.CENTER, 0f)
                if (note.isNotEmpty()) {
                    val es = ns * 0.34f
                    if (ch > ns * 2f) {
                        val pp = paint(if (hol != null) pal.holiday else pal.accent, es, face, Paint.Align.CENTER)
                        c.drawText(fit(pp, note.first(), cw * 0.95f), cx + cw / 2, base + es * 1.4f, pp)
                    } else c.drawCircle(cx + cw / 2, base + ns * 0.3f, ns * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = pal.accent })
                }
            }
        }
    }

    private val DAYS = CalDates.DAYS

    /** Petit mois (annuel, poche). */
    fun mini(c: Canvas, e: Env, r: RectF, y: Int, m: Int, ink: Int) {
        val pal = e.pal; val f = e.p.st.font
        val ts = r.height() * 0.13f
        text(c, CalDates.cap(CalDates.MONTHS[m - 1]), r.centerX(), r.top + ts, ts, pal.accent, f.face(), Paint.Align.CENTER, r.width())
        val g = RectF(r.left, r.top + ts * 1.4f, r.right, r.bottom)
        val cw = g.width() / 7; val ch = g.height() / 7
        val s = minOf(cw, ch) * 0.62f
        val ws = if (e.p.st.sunday) 6 else 0
        for (i in 0 until 7) { val dw = (i + ws) % 7; text(c, DAYS[dw], g.left + i * cw + cw / 2, g.top + ch * 0.75f, s * 0.9f, if (dw >= 5) pal.weekend else ink, f.face(true), Paint.Align.CENTER, 0f) }
        val first = LocalDate.of(y, m, 1); val off = (first.dayOfWeek.value - 1 - ws + 7) % 7
        for (d in 1..first.lengthOfMonth()) {
            val idx = off + d - 1; val col = idx % 7; val row = idx / 7 + 1
            val date = LocalDate.of(y, m, d)
            val color = when { e.hol.containsKey(date) -> pal.holiday; (col + ws) % 7 >= 5 -> pal.weekend; else -> ink }
            if (e.vac.containsKey(date)) c.drawRect(g.left + col * cw, g.top + row * ch + ch * 0.86f, g.left + (col + 1) * cw, g.top + row * ch + ch, Paint().apply { this.color = alpha(pal.accent, 90) })
            text(c, "$d", g.left + col * cw + cw / 2, g.top + row * ch + ch * 0.75f, s, color, f.face(e.ev.containsKey(date)), Paint.Align.CENTER, 0f)
        }
    }

    private fun months12(c: Canvas, e: Env, r: RectF, cols: Int, ink: Int) {
        val rows = 12 / cols
        val gx = r.width() * 0.025f; val gy = r.height() * 0.03f
        val cw = (r.width() - gx * (cols - 1)) / cols; val ch = (r.height() - gy * (rows - 1)) / rows
        for (k in 0 until 12) {
            val mm = e.p.start - 1 + k
            val col = k % cols; val row = k / cols
            mini(c, e, RectF(r.left + col * (cw + gx), r.top + row * (ch + gy), r.left + col * (cw + gx) + cw, r.top + row * (ch + gy) + ch), e.p.year + mm / 12, mm % 12 + 1, ink)
        }
    }

    private fun titleText(e: Env) = e.p.title.ifBlank { "Calendrier" }

    private fun cover(c: Canvas, w: Float, h: Float, e: Env, cfg: CalPage) {
        val land = w > h * 1.15f; val mg = minOf(w, h) * 0.06f; val pal = e.pal; val f = e.p.st.font
        val yearTxt = if (e.p.start == 1) "${e.p.year}" else "${e.p.year}–${e.p.year + 1}"
        when (val l = effective(e, cfg, land)) {
            CalLayout.Full, CalLayout.Magazine, CalLayout.PhotoTop, CalLayout.Frame, CalLayout.Left -> {
                photos(c, e, cfg, RectF(0f, 0f, w, h), 0.6f, Shape.Rect, 0f)
                val top = h * 0.62f
                c.drawRect(RectF(0f, top, w, h), Paint().apply { shader = LinearGradient(0f, top, 0f, h, 0x00000000, 0xB0000000.toInt(), Shader.TileMode.CLAMP) })
                val ys = minOf(w, h) * 0.2f
                text(c, yearTxt, mg, h - mg, ys, android.graphics.Color.WHITE, f.face(), Paint.Align.LEFT, w - 2 * mg)
                text(c, titleText(e), mg, h - mg - ys * 1.05f, ys * 0.38f, alpha(android.graphics.Color.WHITE, 230), f.face(false), Paint.Align.LEFT, w - 2 * mg)
            }
            else -> {
                val a = if (land) RectF(mg, mg, w * 0.6f, h - mg) else RectF(mg, mg, w - mg, h * 0.72f)
                if (l == CalLayout.Minimal) photos(c, e, cfg, a, mg * 0.3f, Shape.Round, mg * 0.3f) else shaped(c, e, cfg, l, a, mg)
                val r = if (land) RectF(w * 0.6f + mg, mg, w - mg, h - mg) else RectF(mg, a.bottom + mg * 0.5f, w - mg, h - mg)
                val ys = minOf(r.height() * 0.55f, r.width() * 0.32f)
                val cx = if (land) r.left else r.centerX(); val al = if (land) Paint.Align.LEFT else Paint.Align.CENTER
                text(c, yearTxt, cx, r.top + ys, ys, pal.accent, f.face(), al, r.width())
                text(c, titleText(e), cx, r.top + ys * 1.55f, ys * 0.35f, pal.ink, f.face(false), al, r.width())
            }
        }
    }

    private fun yearPage(c: Canvas, w: Float, h: Float, e: Env, cfg: CalPage) {
        val mg = minOf(w, h) * 0.05f; val pal = e.pal; val f = e.p.st.font
        val ts = h * 0.07f
        val yearTxt = if (e.p.start == 1) "${e.p.year}" else "${e.p.year}–${e.p.year + 1}"
        val land = w > h
        fun header(ink: Int, x: Float, maxW: Float) {
            monthTitle(c, e, titleText(e), null, x, mg + ts, ts, maxW * 0.7f, ink, pal.accent)
            text(c, yearTxt, x + maxW, mg + ts, ts, pal.accent, f.face(), Paint.Align.RIGHT, maxW * 0.3f)
        }
        when (val l = effective(e, cfg, land)) {
            CalLayout.Minimal -> {
                header(pal.ink, mg, w - 2 * mg)
                months12(c, e, RectF(mg, mg + ts * 1.8f, w - mg, h - mg), if (land) 6 else 3, pal.ink)
            }
            CalLayout.Full, CalLayout.Frame, CalLayout.Magazine -> {
                photos(c, e, cfg, RectF(0f, 0f, w, h), 0.6f, Shape.Rect, 0f)
                val card = RectF(mg, h * 0.4f, w - mg, h - mg)
                c.drawRoundRect(card, mg * 0.4f, mg * 0.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(pal.bg, 225) })
                text(c, yearTxt, mg * 1.5f, h * 0.4f - mg * 0.6f, ts * 1.6f, android.graphics.Color.WHITE, f.face(), Paint.Align.LEFT, 0f)
                months12(c, e, RectF(card.left + mg * 0.5f, card.top + mg * 0.4f, card.right - mg * 0.5f, card.bottom - mg * 0.4f), if (land) 6 else 4, pal.ink)
            }
            CalLayout.Left, CalLayout.Polaroid, CalLayout.Circle, CalLayout.Arch, CalLayout.Stamp -> {
                val a = if (land) RectF(mg, mg, w * 0.34f, h - mg) else RectF(mg, mg, w - mg, h * 0.36f)
                if (l == CalLayout.Left) photos(c, e, cfg, a, mg * 0.25f, Shape.Round, mg * 0.3f) else shaped(c, e, cfg, l, a, mg)
                val r = if (land) RectF(w * 0.34f + mg, mg, w - mg, h - mg) else RectF(mg, a.bottom + mg, w - mg, h - mg)
                monthTitle(c, e, titleText(e), e.p.year, r.left, r.top + ts, ts, r.width(), pal.ink, pal.accent)
                months12(c, e, RectF(r.left, r.top + ts * 1.7f, r.right, r.bottom), if (land) 4 else 3, pal.ink)
            }
            else -> {
                header(pal.ink, mg, w - 2 * mg)
                val a = RectF(mg, mg + ts * 1.6f, w - mg, h * 0.42f)
                photos(c, e, cfg, a, mg * 0.25f, Shape.Round, mg * 0.25f)
                months12(c, e, RectF(mg, a.bottom + mg * 0.6f, w - mg, h - mg), if (land) 6 else 4, pal.ink)
            }
        }
    }

    private fun week(c: Canvas, w: Float, h: Float, e: Env, mon: LocalDate, cfg: CalPage) {
        val mg = minOf(w, h) * 0.06f; val pal = e.pal; val f = e.p.st.font
        val l = effective(e, cfg, true)
        val top = l == CalLayout.PhotoTop || l == CalLayout.Band || l == CalLayout.Full || l == CalLayout.Magazine
        val sun = mon.plusDays(6)
        val head = "Semaine ${CalDates.week(mon)}"
        val range = if (mon.monthValue == sun.monthValue) "${mon.dayOfMonth}–${sun.dayOfMonth} ${CalDates.MONTHS[sun.monthValue - 1]} ${sun.year}"
            else "${mon.dayOfMonth} ${CalDates.MONTHS[mon.monthValue - 1].take(4)}. – ${sun.dayOfMonth} ${CalDates.MONTHS[sun.monthValue - 1].take(4)}. ${sun.year}"
        if (top) {
            val a = RectF(0f, 0f, w, h * 0.42f)
            photos(c, e, cfg, a, 0.6f, Shape.Rect, 0f)
            val ts = h * 0.065f
            monthTitle(c, e, head, null, mg, a.bottom + mg * 0.4f + ts, ts, w * 0.4f, pal.ink, pal.accent)
            text(c, range, w - mg, a.bottom + mg * 0.4f + ts, ts * 0.7f, pal.accent, f.face(false), Paint.Align.RIGHT, w * 0.5f)
            val g = RectF(mg, a.bottom + mg * 0.8f + ts * 1.3f, w - mg, h - mg)
            val cw = g.width() / 7
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.line; style = Paint.Style.STROKE; strokeWidth = 0.2f }
            for (i in 0 until 7) {
                val d = mon.plusDays(i.toLong())
                val cell = RectF(g.left + i * cw, g.top, g.left + (i + 1) * cw, g.bottom)
                c.drawRect(cell, line)
                val hol = e.hol[d]
                val col = when { hol != null -> pal.holiday; i >= 5 -> pal.weekend; else -> pal.ink }
                val s = minOf(cw * 0.22f, g.height() * 0.13f)
                text(c, CalDates.DAYS_LONG[i].take(3) + ".", cell.left + cw * 0.08f, cell.top + s * 1.1f, s * 0.8f, col, f.face(false), Paint.Align.LEFT, cw * 0.9f)
                text(c, "${d.dayOfMonth}", cell.left + cw * 0.08f, cell.top + s * 2.4f, s * 1.3f, col, f.face(), Paint.Align.LEFT, 0f)
                (listOfNotNull(hol) + e.ev[d].orEmpty() + listOfNotNull(e.vac[d]?.takeIf { e.vac[d.minusDays(1)] != it || i == 0 })).take(3).forEachIndexed { k, t ->
                    val pp = paint(pal.accent, s * 0.62f, f.face(false))
                    c.drawText(fit(pp, t, cw * 0.86f), cell.left + cw * 0.08f, cell.top + s * 3.3f + k * s * 0.8f, pp)
                }
            }
        } else {
            val split = 0.45f
            val a = RectF(mg, mg, w * split, h - mg)
            if (l == CalLayout.Left || l == CalLayout.Collage || l == CalLayout.Minimal) photos(c, e, cfg, a, mg * 0.25f, Shape.Round, mg * 0.3f)
            else shaped(c, e, cfg, l, a, mg)
            val r = RectF(w * split + mg, mg, w - mg, h - mg)
            val ts = r.height() * 0.1f
            monthTitle(c, e, head, null, r.left, r.top + ts, ts, r.width(), pal.ink, pal.accent)
            text(c, range, r.left, r.top + ts * 1.75f, ts * 0.55f, pal.accent, f.face(false), Paint.Align.LEFT, r.width())
            val g = RectF(r.left, r.top + ts * 2.3f, r.right, r.bottom)
            val rh = g.height() / 7
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.line; strokeWidth = 0.2f }
            for (i in 0 until 7) {
                val d = mon.plusDays(i.toLong())
                val yb = g.top + i * rh
                val hol = e.hol[d]
                val col = when { hol != null -> pal.holiday; i >= 5 -> pal.weekend; else -> pal.ink }
                val s = rh * 0.42f
                text(c, "${d.dayOfMonth}", r.left, yb + rh * 0.68f, s * 1.2f, col, f.face(), Paint.Align.LEFT, 0f)
                text(c, CalDates.DAYS_LONG[i], r.left + s * 1.6f, yb + rh * 0.62f, s * 0.75f, col, f.face(false), Paint.Align.LEFT, r.width() * 0.3f)
                val note = (listOfNotNull(hol) + e.ev[d].orEmpty() + listOfNotNull(e.vac[d]?.takeIf { e.vac[d.minusDays(1)] != it || i == 0 })).joinToString(" · ")
                if (note.isNotEmpty()) {
                    val pp = paint(pal.accent, s * 0.7f, f.face(false), Paint.Align.RIGHT)
                    c.drawText(fit(pp, note, r.width() * 0.5f), r.right, yb + rh * 0.62f, pp)
                }
                c.drawLine(r.left, yb + rh, r.right, yb + rh, line)
            }
        }
    }

    private fun card(c: Canvas, w: Float, h: Float, e: Env, cfg: CalPage) {
        val f = e.p.st.font; val mg = h * 0.08f
        photos(c, e, cfg, RectF(0f, 0f, w, h), 0.4f, Shape.Rect, 0f)
        c.drawRect(RectF(0f, h * 0.55f, w, h), Paint().apply { shader = LinearGradient(0f, h * 0.55f, 0f, h, 0x00000000, 0xA0000000.toInt(), Shader.TileMode.CLAMP) })
        val ys = h * 0.24f
        text(c, "${e.p.year}", w - mg, h - mg, ys, android.graphics.Color.WHITE, f.face(), Paint.Align.RIGHT, w * 0.5f)
        if (e.p.title.isNotBlank()) text(c, e.p.title, mg, h - mg, ys * 0.42f, android.graphics.Color.WHITE, f.face(false), Paint.Align.LEFT, w * 0.45f)
    }

    private fun back(c: Canvas, w: Float, h: Float, e: Env) {
        val mg = h * 0.05f
        months12(c, e, RectF(mg, mg, w - mg, h - mg), 4, e.pal.ink)
    }
}

// ===================== Assistant =====================

object CalAssist {
    private fun dist(a: Int, b: Int) = minOf(abs(a - b), 12 - abs(a - b))

    /** Répartit les photos : mois de prise de vue d'abord, puis saison la plus proche, puis meilleure note. */
    fun compose(p: CalProj, ph: List<CalPhoto>): CalProj {
        val sl = CalEngine.slots(p)
        if (ph.isEmpty()) return p.copy(pages = List(sl.size) { CalPage() })
        val order = ph.indices.sortedByDescending { ph[it].score }
        val pages = MutableList(sl.size) { CalPage() }
        val used = BooleanArray(ph.size)
        when (p.format.kind) {
            CalKind.Month -> {
                val monthIdx = sl.indices.filter { sl[it] is CalSlot.Month }
                // 1. photo du même mois
                monthIdx.forEach { i ->
                    val m = CalEngine.monthOf(sl[i])!!
                    order.firstOrNull { !used[it] && ph[it].month == m }?.let { used[it] = true; pages[i] = CalPage(listOf(it)) }
                }
                // 2. mois vides : saison la plus proche
                monthIdx.filter { pages[it].photos.isEmpty() }.forEach { i ->
                    val m = CalEngine.monthOf(sl[i])!!
                    order.filter { !used[it] }.minByOrNull { j -> (ph[j].month?.let { dist(it, m) } ?: 3) * 10 - ph[j].score }
                        ?.let { used[it] = true; pages[i] = CalPage(listOf(it)) }
                }
                // 3. pas assez de photos : réutilise les meilleures
                var k = 0
                monthIdx.filter { pages[it].photos.isEmpty() }.forEach { i -> pages[i] = CalPage(listOf(order[k++ % order.size])) }
                // 4. photos en trop : collages (jusqu'à 4 par mois), même mois d'abord
                if (order.count { !used[it] } >= 3) {
                    var changed = true
                    while (changed) {
                        changed = false
                        monthIdx.forEach { i ->
                            if (pages[i].photos.size >= 4) return@forEach
                            val m = CalEngine.monthOf(sl[i])!!
                            val j = order.firstOrNull { !used[it] && ph[it].month == m }
                                ?: order.filter { !used[it] }.minByOrNull { j -> (ph[j].month?.let { dist(it, m) } ?: 3) * 10 - ph[j].score }
                            if (j != null) { used[j] = true; pages[i] = pages[i].copy(photos = pages[i].photos + j); changed = true }
                        }
                    }
                }
                if (p.cover && sl.firstOrNull() == CalSlot.Cover) pages[0] = CalPage(listOf(order.first()))
            }
            CalKind.Year -> {
                val pick = mutableListOf<Int>(); val months = mutableSetOf<Int?>()
                order.forEach { if (pick.size < 6 && (ph[it].month == null || months.add(ph[it].month))) pick += it }
                order.forEach { if (pick.size < 6 && it !in pick) pick += it }
                pages[0] = CalPage(pick.take(if (p.st.layout.single) 1 else 6))
            }
            CalKind.Week -> {
                var cyc = 0
                sl.forEachIndexed { i, s ->
                    val m = CalEngine.monthOf(s)
                    val j = order.firstOrNull { !used[it] && ph[it].month == m } ?: order.firstOrNull { !used[it] } ?: order[cyc++ % order.size]
                    used[j] = true; pages[i] = CalPage(listOf(j))
                }
            }
            CalKind.Pocket -> sl.indices.forEach { i -> if (sl[i] is CalSlot.Card) pages[i] = CalPage(listOf(order[i % order.size])) }
        }
        // Légendes et filtres de page conservés.
        return p.copy(pages = pages.mapIndexed { i, pg -> p.page(i).let { o -> pg.copy(caption = o.caption, filter = o.filter, focus = o.focus.filterKeys { it in pg.photos }) } })
    }

    /** Thème conseillé selon les teintes des photos. */
    fun suggest(ph: List<CalPhoto>): Pair<Int, String> {
        if (ph.isEmpty()) return 0 to "Thème classique."
        val sat = ph.map { it.sat }.average().toFloat()
        val lum = ph.map { it.lum }.average().toFloat()
        var s = 0.0; var co = 0.0
        ph.forEach { val a = Math.toRadians(it.hue.toDouble()); s += sin(a) * it.sat; co += cos(a) * it.sat }
        var hue = Math.toDegrees(atan2(s, co)).toFloat(); if (hue < 0) hue += 360f
        val winter = ph.count { it.month in listOf(12, 1, 2) } > ph.size / 2
        fun idx(n: String) = CAL_PRESETS.indexOfFirst { it.name == n }.coerceAtLeast(0)
        return when {
            sat < 0.12f -> idx("Graphique N&B") to "Photos peu colorées → thème noir et blanc « Graphique N&B »."
            lum < 0.32f -> idx("Nuit étoilée") to "Photos plutôt sombres → fond nuit « Nuit étoilée »."
            winter -> idx("Flocons") to "Photos d'hiver majoritaires → « Flocons »."
            ph.size >= 24 -> idx("Album souvenirs") to "Beaucoup de photos → collages « Album souvenirs »."
            hue < 50f || hue >= 330f -> idx("Feuilles d'automne") to "Teintes chaudes dominantes → « Feuilles d'automne »."
            hue < 75f -> idx("Soleil") to "Teintes jaunes dominantes → « Soleil »."
            hue < 165f -> idx("Herbier") to "Teintes vertes dominantes → « Herbier »."
            hue < 260f -> idx("Bord de mer") to "Teintes bleues dominantes → « Bord de mer »."
            else -> idx("Lavande") to "Teintes violettes dominantes → « Lavande »."
        }
    }

    /** Conseils et vérifications avant impression. */
    fun tips(p: CalProj, ph: List<CalPhoto>): List<Pair<Boolean, String>> {
        val out = mutableListOf<Pair<Boolean, String>>()
        val f = p.format; val sl = CalEngine.slots(p)
        if (ph.isEmpty()) return listOf(false to "Ajoutez des photos : ${if (f.kind == CalKind.Month) "12 à 13" else if (f.kind == CalKind.Week) "jusqu'à 53" else "6 à 10"} conseillées.")
        if (f.kind == CalKind.Month) {
            val need = 12 + if (p.cover) 1 else 0
            val matched = sl.indices.count { i -> val m = CalEngine.monthOf(sl[i]); m != null && p.page(i).photos.any { ph.getOrNull(it)?.month == m } }
            if (ph.size < 12) out += false to "${ph.size} photos pour $need pages : certaines sont réutilisées."
            out += (matched >= 6) to "$matched mois illustrés par une photo prise ce mois-là."
            val collages = sl.indices.count { p.page(it).photos.size > 1 }
            if (collages > 0) out += true to "$collages mois en collage (photos en plus)."
        }
        val needPx = (maxOf(f.w, f.h) * 0.6f / 25.4f * 150f).toInt()
        val low = p.pages.flatMap { it.photos }.distinct().count { ph.getOrNull(it)?.let { x -> x.px < needPx } == true }
        if (low > 0) out += false to "$low photo(s) en basse définition pour ce format (< $needPx px)."
        if (p.smart && f.land) {
            val turned = p.pages.count { it.photos.size == 1 && ph.getOrNull(it.photos[0])?.wide == false }
            if (turned > 0) out += true to "$turned photo(s) verticale(s) : mise en page adaptée automatiquement."
        }
        when (f) {
            CalFormat.WallA3 -> out += false to "La G3501 imprime jusqu'au A4 : « Imprimer » réduit en A4 ; « Enregistrer » en format réel pour un imprimeur."
            CalFormat.Desk -> out += true to "2 mois par feuille : coupez au repère, reliez par spirale ou anneaux sur un chevalet."
            CalFormat.Postcard, CalFormat.Weekly -> out += true to "4 cartes par feuille : coupez aux repères ; papier carte 250 g conseillé."
            CalFormat.Pocket -> out += true to "Feuille 1 = recto, feuille 2 = verso : utilisez le recto-verso manuel, puis coupez."
            else -> {}
        }
        out += true to "Papier photo mat 170–250 g, qualité élevée, séchage conseillé."
        return out
    }
}
