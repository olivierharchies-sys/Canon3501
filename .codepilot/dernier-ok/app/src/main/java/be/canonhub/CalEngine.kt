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
