package be.canonhub

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Scan de livre ouvert : séparation des deux pages au pli, ombre du pli et des bords effacée,
 * doigts effacés dans les marges, courbure atténuée (option), chaque page redressée.
 */
object Book {
    data class Opts(val curve: Boolean = true, val fingers: Boolean = true)

    /** Renvoie les deux pages dans l'ordre de lecture (gauche puis droite, ou haut puis bas). */
    fun split(src: Bitmap, o: Opts = Opts()): List<Bitmap> {
        // Pli horizontal (livre posé en travers de la vitre A4) : on travaille pivoté d'un quart de tour.
        val horiz = gutterHorizontal(src)
        val b = if (horiz) Images.rotate(src, 90) else src
        val bg = paperProfile(b)
        val gx = gutter(bg, b.width)
        val flat = flatten(b, bg)
        if (o.fingers) eraseFingers(flat, gx)
        val left = Bitmap.createBitmap(flat, 0, 0, gx.coerceAtLeast(1), flat.height)
        val right = Bitmap.createBitmap(flat, gx.coerceAtMost(flat.width - 1), 0, (flat.width - gx).coerceAtLeast(1), flat.height)
        var pages = listOf(left, right)
        if (o.curve) pages = listOf(uncurl(left, bg, 0, true), uncurl(right, bg, gx, false))
        pages = pages.map { Images.deskew(it) }
        // Pivot inverse : la page du haut (devenue droite) d'abord.
        return if (horiz) pages.reversed().map { Images.rotate(it, 270) } else pages
    }

    private fun lum(c: Int) = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000

    /** Bande centrale la plus sombre : horizontale ou verticale ? */
    private fun gutterHorizontal(src: Bitmap): Boolean {
        val s = Bitmap.createScaledBitmap(src, 300, (300f * src.height / src.width).roundToInt().coerceAtLeast(10), true)
        val w = s.width; val h = s.height
        val px = IntArray(w * h).also { s.getPixels(it, 0, w, 0, 0, w, h) }
        fun minBand(n: Int, at: (Int) -> Double): Double = (n * 3 / 10 until n * 7 / 10).minOf(at)
        val col = minBand(w) { x -> (0 until h).sumOf { y -> lum(px[y * w + x]).toDouble() } / h }
        val row = minBand(h) { y -> (0 until w).sumOf { x -> lum(px[y * w + x]).toDouble() } / w }
        return row < col - 4
    }

    /** Blanc du papier par colonne (90e centile de luminosité), lissé. */
    private fun paperProfile(b: Bitmap): FloatArray {
        val w = b.width; val h = b.height
        val step = (h / 400).coerceAtLeast(1)
        val row = IntArray(w)
        val hist = Array(w) { IntArray(64) }
        var n = 0
        var y = 0
        while (y < h) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) hist[x][lum(row[x]) shr 2]++
            n++; y += step
        }
        val raw = FloatArray(w) { x ->
            val hx = hist[x]; var acc = 0; val want = n * 9 / 10
            var k = 0
            while (k < 63 && acc + hx[k] < want) { acc += hx[k]; k++ }
            (k * 4 + 2).toFloat()
        }
        // Lissage (fenêtre ~1 % de la largeur).
        val r = (w / 100).coerceAtLeast(2)
        return FloatArray(w) { x ->
            var s = 0f; var c = 0
            for (i in maxOf(0, x - r)..minOf(w - 1, x + r)) { s += raw[i]; c++ }
            (s / c).coerceAtLeast(40f)
        }
    }

    /** Pli : colonne la plus sombre au centre (30–70 %) ; milieu si rien de net. */
    private fun gutter(bg: FloatArray, w: Int): Int {
        val a = w * 3 / 10; val z = w * 7 / 10
        var best = w / 2; var v = Float.MAX_VALUE
        for (x in a until z) if (bg[x] < v) { v = bg[x]; best = x }
        val med = bg.sorted()[bg.size / 2]
        return if (med - v > 8f) best else w / 2
    }

    /** Divise chaque colonne par son blanc : ombre du pli et des bords retirée. */
    private fun flatten(b: Bitmap, bg: FloatArray): Bitmap {
        val w = b.width; val h = b.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val gain = FloatArray(w) { (255f / bg[it]).coerceIn(1f, 4f) }
        val row = IntArray(w)
        for (y in 0 until h) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val g = gain[x]
                if (g <= 1.01f) continue
                val c = row[x]
                val r = ((c shr 16 and 0xFF) * g).toInt().coerceAtMost(255)
                val gg = ((c shr 8 and 0xFF) * g).toInt().coerceAtMost(255)
                val bb = ((c and 0xFF) * g).toInt().coerceAtMost(255)
                row[x] = (0xFF shl 24) or (r shl 16) or (gg shl 8) or bb
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        return out
    }

    private fun skin(c: Int): Boolean {
        val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
        return r > 95 && g > 40 && b > 20 && r > g && r > b && r - minOf(g, b) > 15 && abs(r - g) > 15
    }

    /** Doigts dans les marges extérieures (12 % de chaque côté) et près du pli : remplacés par du blanc. */
    private fun eraseFingers(b: Bitmap, gx: Int) {
        val w = b.width; val h = b.height
        val band = w * 12 / 100
        val zones = listOf(0 until band, (w - band).coerceAtLeast(0) until w)
        val row = IntArray(w)
        for (y in 0 until h) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            var hit = false
            for (z in zones) {
                var x = z.first
                while (x <= z.last) {
                    if (skin(row[x])) {
                        // Élargit de quelques pixels (contour du doigt).
                        for (i in maxOf(0, x - 4)..minOf(w - 1, x + 4)) row[i] = -1
                        hit = true; x += 5
                    } else x++
                }
            }
            if (hit) b.setPixels(row, 0, w, 0, y, w, 1)
        }
    }

    /**
     * Courbure (expérimental) : près du pli, la page fuit et le texte est tassé en largeur.
     * Les colonnes ombrées sont élargies selon la profondeur de l'ombre d'origine.
     */
    private fun uncurl(p: Bitmap, bg: FloatArray, off: Int, left: Boolean): Bitmap {
        val w = p.width; val h = p.height
        if (w < 10) return p
        val top = bg.maxOrNull() ?: 255f
        val k = 0.8f
        val weight = FloatArray(w) { x ->
            val d = (1f - bg[(off + x).coerceIn(0, bg.size - 1)] / top).coerceIn(0f, 0.5f)
            1f + k * d
        }
        // Seule la moitié côté pli est concernée.
        for (x in 0 until w) { val near = if (left) x > w / 2 else x < w / 2; if (!near) weight[x] = 1f }
        val cum = FloatArray(w + 1)
        for (x in 0 until w) cum[x + 1] = cum[x] + weight[x]
        val nw = cum[w].roundToInt()
        if (nw <= w + 2) return p
        // Colonne source pour chaque colonne de sortie.
        val map = IntArray(nw)
        var sx = 0
        for (x in 0 until nw) {
            while (sx < w - 1 && cum[sx + 1] <= x) sx++
            map[x] = sx
        }
        val out = Bitmap.createBitmap(nw, h, Bitmap.Config.ARGB_8888)
        val src = IntArray(w); val dst = IntArray(nw)
        for (y in 0 until h) {
            p.getPixels(src, 0, w, 0, y, w, 1)
            for (x in 0 until nw) dst[x] = src[map[x]]
            out.setPixels(dst, 0, nw, 0, y, nw, 1)
        }
        // Largeur d'origine conservée (pages de même taille).
        return Bitmap.createScaledBitmap(out, w, h, true)
    }
}
