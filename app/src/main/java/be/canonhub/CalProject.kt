package be.canonhub

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

// ===================== Vacances scolaires =====================

object CalVac {
    private val RE = Regex("""^\s*(\d{1,2})[/.](\d{1,2})(?:[/.](\d{2,4}))?\s*(?:-|–|→|au)\s*(\d{1,2})[/.](\d{1,2})(?:[/.](\d{2,4}))?\s*(.*)$""")

    private fun yr(s: String) = s.takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }

    /** Jours de vacances → libellé. Sans année : chaque année (fin avant début = année suivante). */
    fun days(text: String, years: IntRange): Map<LocalDate, String> {
        val out = HashMap<LocalDate, String>()
        text.lines().forEach { l ->
            val g = RE.find(l)?.groupValues ?: return@forEach
            val lab = g[7].trim().ifEmpty { "Vacances" }
            val y1 = yr(g[3]); val y2 = yr(g[6])
            val starts = if (y1 != null) listOf(y1) else years.toList()
            starts.forEach { y ->
                val a = runCatching { LocalDate.of(y, g[2].toInt(), g[1].toInt()) }.getOrNull() ?: return@forEach
                var b = runCatching { LocalDate.of(y2 ?: y, g[5].toInt(), g[4].toInt()) }.getOrNull() ?: return@forEach
                if (y2 == null && b.isBefore(a)) b = b.plusYears(1)
                var d = a; var n = 0
                while (!d.isAfter(b) && n++ < 120) { out.putIfAbsent(d, lab); d = d.plusDays(1) }
            }
        }
        return out
    }

    private val F = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private fun line(a: LocalDate, b: LocalDate, l: String) = "${a.format(F)}-${b.format(F)} $l"
    private fun monday(d: LocalDate) = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Fédération Wallonie-Bruxelles (calendrier 2022), année scolaire [y]–[y]+1. Dates calculées : à vérifier. */
    private fun fwb(y: Int): List<String> {
        val aut = monday(LocalDate.of(y, 11, 1)).minusWeeks(1)
        val win = monday(LocalDate.of(y, 12, 25))
        val resume = win.plusWeeks(2)
        val carn = monday(CalDates.easter(y + 1).minusDays(47))
        val det = if (java.time.temporal.ChronoUnit.WEEKS.between(resume, carn) == 6L) carn else resume.plusWeeks(7)
        val spr = monday(LocalDate.of(y + 1, 5, 1))
        val sumStart = LocalDate.of(y + 1, 7, 1).with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)).plusDays(1)
        val sumEnd = monday(LocalDate.of(y + 1, 8, 29)).minusDays(1)
        return listOf(
            line(aut, aut.plusDays(13), "Congé d'automne"),
            line(win, win.plusDays(13), "Vacances d'hiver"),
            line(det, det.plusDays(13), "Congé de détente"),
            line(spr, spr.plusDays(13), "Vacances de printemps"),
            line(sumStart, sumEnd, "Vacances d'été"),
        )
    }

    /** Communauté flamande, année scolaire [y]–[y]+1. */
    private fun vl(y: Int): List<String> {
        val n1 = LocalDate.of(y, 11, 1)
        val aut = if (n1.dayOfWeek == DayOfWeek.SUNDAY) n1.plusDays(1) else monday(n1)
        val x = LocalDate.of(y, 12, 25)
        val win = if (x.dayOfWeek.value >= 6) x.with(TemporalAdjusters.next(DayOfWeek.MONDAY)) else monday(x)
        val e = CalDates.easter(y + 1)
        val krok = monday(e.minusDays(47))
        val firstAprMon = LocalDate.of(y + 1, 4, 1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
        val pas = when {
            e.monthValue == 3 -> e.plusDays(1)
            e.isAfter(LocalDate.of(y + 1, 4, 15)) -> e.minusDays(13)
            else -> firstAprMon
        }
        return listOf(
            line(aut, aut.plusDays(6), "Herfstvakantie"),
            line(win, win.plusDays(13), "Kerstvakantie"),
            line(krok, krok.plusDays(6), "Krokusvakantie"),
            line(pas, pas.plusDays(13), "Paasvakantie"),
            line(LocalDate.of(y + 1, 7, 1), LocalDate.of(y + 1, 8, 31), "Zomervakantie"),
        )
    }

    /**
     * Dates officielles téléchargées (OpenHolidays API, reprise des calendriers des Communautés).
     * [kind] 1 = FWB (BE-FR), 2 = Flandre (BE-NL). Années pas encore publiées : complétées par le calcul, « (estimé) ».
     */
    fun fetch(kind: Int, year: Int, start: Int): Pair<String, Int> {
        val a = LocalDate.of(year, start, 1); val b = a.plusYears(1).minusDays(1)
        val code = if (kind == 1) "BE-FR" else "BE-NL"
        val url = java.net.URL("https://openholidaysapi.org/SchoolHolidays?countryIsoCode=BE&languageIsoCode=" +
            (if (kind == 1) "FR" else "NL") + "&validFrom=$a&validTo=$b")
        val con = (url.openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 8000; readTimeout = 10000; setRequestProperty("Accept", "application/json")
        }
        val body = try {
            if (con.responseCode != 200) throw java.io.IOException("serveur : code ${con.responseCode}")
            con.inputStream.bufferedReader().use { it.readText() }
        } finally { con.disconnect() }
        val arr = JSONArray(body)
        val got = (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { o -> o.toString().contains("\"$code\"") }
            .mapNotNull { o ->
                val s0 = runCatching { LocalDate.parse(o.getString("startDate")) }.getOrNull() ?: return@mapNotNull null
                val e0 = runCatching { LocalDate.parse(o.getString("endDate")) }.getOrNull() ?: return@mapNotNull null
                val names = o.optJSONArray("name")
                val lab = names?.let { n -> (0 until n.length()).map { n.getJSONObject(it).optString("text") }.firstOrNull { it.isNotBlank() } } ?: "Vacances"
                Triple(s0, e0, lab)
            }.sortedBy { it.first.toEpochDay() }.distinctBy { it.first }
        if (got.isEmpty()) throw java.io.IOException("aucune date publiée pour cette période")
        val last = got.maxBy { it.second.toEpochDay() }.second
        val est = preset(kind, year, start).lines().filter { l ->
            val d = days(l, year..year).keys
            d.isNotEmpty() && d.all { it.isAfter(last) }
        }.map { "$it (estimé)" }
        return (got.map { line(it.first, it.second, it.third) } + est).joinToString("\n") to got.size
    }

    /** Lignes pré-remplies couvrant le calendrier (début [year]/[start], 12 mois). 1 = FWB, 2 = Flandre. */
    fun preset(kind: Int, year: Int, start: Int): String {
        val a = LocalDate.of(year, start, 1); val b = a.plusYears(1)
        return ((year - 1)..year).flatMap { if (kind == 1) fwb(it) else vl(it) }.filter { l ->
            val d = days(l, year..year)
            d.keys.any { !it.isBefore(a) && it.isBefore(b) }
        }.joinToString("\n")
    }
}

// ===================== Projets enregistrés =====================

class CalSaved(val name: String, val date: Long, val photos: Int, val dir: File)

object CalProjects {
    private fun root(ctx: Context) = File(ctx.filesDir, "calendriers").apply { mkdirs() }
    private fun safe(n: String) = n.trim().replace(Regex("""[\\/:*?"<>|\n]"""), "_").take(60).ifBlank { "Calendrier" }

    fun list(ctx: Context): List<CalSaved> = root(ctx).listFiles()?.mapNotNull { d ->
        val f = File(d, "projet.json"); if (!f.exists()) return@mapNotNull null
        runCatching {
            val o = JSONObject(f.readText())
            CalSaved(o.optString("name", d.name), f.lastModified(), o.optJSONArray("photos")?.length() ?: 0, d)
        }.getOrNull()
    }?.sortedByDescending { it.date }.orEmpty()

    /** Autorisation durable sur une photo choisie (sélecteur Android). */
    fun persist(ctx: Context, u: Uri) {
        runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private fun persisted(ctx: Context, u: Uri) = ctx.contentResolver.persistedUriPermissions.any { it.uri == u && it.isReadPermission }

    /** Enregistre ; les photos sans accès durable sont copiées dans le projet. Renvoie les photos à jour. */
    fun save(ctx: Context, name: String, p: CalProj, ph: List<CalPhoto>): List<CalPhoto> {
        val d = File(root(ctx), safe(name)).apply { mkdirs() }
        val pd = File(d, "photos").apply { mkdirs() }
        val out = ph.mapIndexed { i, x ->
            val path = x.uri.path.orEmpty()
            val keep = (x.uri.scheme == "file" && path.startsWith(pd.absolutePath)) || (x.uri.scheme == "content" && persisted(ctx, x.uri))
            if (keep) x else {
                val f = File(pd, "%03d-%d.jpg".format(i, System.currentTimeMillis() % 100000))
                val b = CalImg.load(ctx, x.uri, 3200, cache = false) ?: return@mapIndexed x
                f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                CalPhoto(Uri.fromFile(f), x.taken, x.wide, x.px, x.hue, x.sat, x.lum, x.score)
            }
        }
        // Copies devenues inutiles supprimées.
        val used = out.mapNotNull { it.uri.path }.toSet()
        pd.listFiles()?.forEach { if (it.absolutePath !in used) it.delete() }
        val o = JSONObject().put("name", name.trim()).put("proj", projJson(p))
            .put("photos", JSONArray(out.map { photoJson(it) }))
        File(d, "projet.json").writeText(o.toString())
        return out
    }

    fun load(s: CalSaved): Triple<String, CalProj, List<CalPhoto>> {
        val o = JSONObject(File(s.dir, "projet.json").readText())
        val ph = o.optJSONArray("photos")?.let { a -> List(a.length()) { photoOf(a.getJSONObject(it)) } }.orEmpty()
        return Triple(o.optString("name", s.name), projOf(o.getJSONObject("proj")), ph)
    }

    fun delete(s: CalSaved) { s.dir.deleteRecursively() }

    // ---------- JSON ----------

    private fun photoJson(x: CalPhoto) = JSONObject().put("uri", x.uri.toString()).put("taken", x.taken ?: 0L).put("wide", x.wide)
        .put("px", x.px).put("hue", x.hue.toDouble()).put("sat", x.sat.toDouble()).put("lum", x.lum.toDouble()).put("score", x.score.toDouble())

    private fun photoOf(o: JSONObject) = CalPhoto(
        Uri.parse(o.getString("uri")), o.optLong("taken").takeIf { it > 0 }, o.optBoolean("wide", true), o.optInt("px"),
        o.optDouble("hue").toFloat(), o.optDouble("sat").toFloat(), o.optDouble("lum").toFloat(), o.optDouble("score").toFloat(),
    )

    private inline fun <reified E : Enum<E>> en(s: String?, d: E): E = s?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: d

    private fun styleJson(s: CalStyle) = JSONObject().put("layout", s.layout.name).put("pal", s.pal).put("font", s.font.name)
        .put("boxes", s.boxes).put("weekNums", s.weekNums).put("accent", s.accent ?: 0L).put("filter", s.filter.name)
        .put("titleSize", s.titleSize).put("sunday", s.sunday).put("moon", s.moon).put("bg", s.bg ?: 0L)
        .put("pattern", s.pattern.name).put("blurBg", s.blurBg)

    private fun styleOf(o: JSONObject) = CalStyle(
        en(o.optString("layout"), CalLayout.PhotoTop), o.optInt("pal"), en(o.optString("font"), CalFont.Modern),
        o.optBoolean("boxes", true), o.optBoolean("weekNums"), o.optLong("accent").takeIf { it != 0L },
        en(o.optString("filter"), CalFilter.None), o.optInt("titleSize", 1), o.optBoolean("sunday"), o.optBoolean("moon"),
        o.optLong("bg").takeIf { it != 0L }, en(o.optString("pattern"), CalPattern.None), o.optBoolean("blurBg"),
    )

    private fun pageJson(p: CalPage) = JSONObject().put("photos", JSONArray(p.photos)).put("layout", p.layout?.name ?: "")
        .put("fit", p.fit).put("align", p.align).put("caption", p.caption).put("filter", p.filter?.name ?: "")
        .put("focus", JSONObject().apply {
            p.focus.forEach { (k, f) -> put("$k", JSONArray(listOf(f.x.toDouble(), f.y.toDouble(), f.zoom.toDouble()))) }
        })

    private fun pageOf(o: JSONObject): CalPage {
        val a = o.optJSONArray("photos")
        val fo = o.optJSONObject("focus")
        return CalPage(
            a?.let { x -> List(x.length()) { x.getInt(it) } }.orEmpty(),
            o.optString("layout").takeIf { it.isNotEmpty() }?.let { en(it, CalLayout.PhotoTop) },
            o.optBoolean("fit"), o.optInt("align", 1), o.optString("caption"),
            o.optString("filter").takeIf { it.isNotEmpty() }?.let { en(it, CalFilter.None) },
            fo?.let { j ->
                j.keys().asSequence().associate { k ->
                    val v = j.getJSONArray(k)
                    k.toInt() to CalFocus(v.getDouble(0).toFloat(), v.getDouble(1).toFloat(), v.getDouble(2).toFloat())
                }
            }.orEmpty(),
        )
    }

    private fun projJson(p: CalProj) = JSONObject().put("format", p.format.name).put("year", p.year).put("start", p.start)
        .put("title", p.title).put("st", styleJson(p.st)).put("preset", p.preset).put("holidays", p.holidays)
        .put("events", p.events).put("feasts", p.feasts).put("vac", p.vac).put("cover", p.cover).put("smart", p.smart)
        .put("pages", JSONArray(p.pages.map { pageJson(it) }))

    private fun projOf(o: JSONObject) = CalProj(
        en(o.optString("format"), CalFormat.WallA4), o.optInt("year", defaultCalYear()), o.optInt("start", 1),
        o.optString("title"), o.optJSONObject("st")?.let { styleOf(it) } ?: CalStyle(), o.optInt("preset", -1),
        o.optInt("holidays", 1), o.optString("events"), o.optBoolean("feasts"), o.optString("vac"),
        o.optBoolean("cover", true), o.optBoolean("smart", true),
        o.optJSONArray("pages")?.let { a -> List(a.length()) { pageOf(a.getJSONObject(it)) } }.orEmpty(),
    )
}
