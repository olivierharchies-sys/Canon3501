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
