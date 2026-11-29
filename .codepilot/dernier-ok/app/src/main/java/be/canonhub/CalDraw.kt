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
