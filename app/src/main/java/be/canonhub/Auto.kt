package be.canonhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Prénumérisation rapide (75 dpi) : plus petite zone, depuis le coin repère, contenant les documents. */
object ScanFast {
    suspend fun zone(ctx: Context, ip: String, count: Int): Area {
        val pre = ScanService.keep(ctx) { Escl.scan(ip, 75, true, Area.A4) }
        val ext = withContext(Dispatchers.Default) {
            Images.decode(pre, 1000)?.let { b -> Images.docExtents(b, 75f * b.width / (Area.A4.w * 75 / 300).coerceAtLeast(1), count) }
        }
        if (ext.isNullOrEmpty()) return Area.A4
        val r = ext.maxOf { it.right } + 3f; val btm = ext.maxOf { it.bottom } + 3f
        return listOf(Area.Card, Area.Photo, Area.A5, Area.A4)
            .firstOrNull { it.w / 300f * 25.4f >= r && it.h / 300f * 25.4f >= btm } ?: Area.A4
    }
}

/** Scan « 1 clic » : profil mémorisé (zone, résolution, couleur, type), enregistré dans Documents. */
object QuickScan {
    data class Profile(
        val area: Area = Area.A4, val dpi: Int = 300, val color: Boolean = true,
        val type: OutType = OutType.PDF, val straight: Boolean = true, val share: Boolean = false,
    )

    fun load(p: PrinterPrefs) = Profile(
        runCatching { Area.valueOf(p.str("qsArea", "A4")) }.getOrDefault(Area.A4),
        p.int("qsDpi", 300), p.bool("qsColor", true),
        runCatching { OutType.valueOf(p.str("qsType", "PDF")) }.getOrDefault(OutType.PDF),
        p.bool("qsStraight", true), p.bool("qsShare", false),
    )

    fun save(p: PrinterPrefs, f: Profile) {
        p.setStr("qsArea", f.area.name); p.setInt("qsDpi", f.dpi); p.setBool("qsColor", f.color)
        p.setStr("qsType", f.type.name); p.setBool("qsStraight", f.straight); p.setBool("qsShare", f.share)
    }

    /** Numérise, enregistre ; renvoie le fichier, son type et le profil utilisé. */
    suspend fun run(ctx: Context): Triple<Uri, String, Profile> {
        val p = PrinterPrefs(ctx)
        if (p.ip.isBlank()) throw IOException("adresse IP non configurée")
        val f = load(p)
        val jpg = ScanService.keep(ctx) { Escl.scan(p.ip, f.dpi, f.color, f.area) }
        p.bump("scans")
        val b = withContext(Dispatchers.Default) {
            Images.decode(jpg, 3508)?.let { if (f.straight) Images.deskew(it) else it }
        } ?: throw IOException("image illisible")
        val t = f.type
        val uri = Output.save(ctx, t, null, Output.name(p.str("scanName", Output.DEFAULT_NAME))) { o ->
            withContext(Dispatchers.Default) {
                when (t) {
                    OutType.PDF -> {
                        val pdf = PdfOut(o)
                        val pw = 595f; val ph = 842f
                        val sc = minOf(pw / b.width, ph / b.height)
                        val dw = b.width * sc; val dh = b.height * sc
                        pdf.page(pw, ph, Images.jpeg(b, 85), b.width, b.height, (pw - dw) / 2, 0f, dw, dh)
                        pdf.close()
                    }
                    OutType.TIFF -> Tiff.write(o, 1) { Output.tiffPage(b, f.dpi) }
                    else -> o.write(Output.encode(b, t, 90))
                }
            }
        }
        return Triple(uri, t.mime, f)
    }
}

/** Suivi d'une impression envoyée : fin, bourrage, papier, capot, imprimante injoignable. */
object PrintWatch {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var running: kotlinx.coroutines.Job? = null

    fun start(ctx: Context, ip: String, label: String) {
        val app = ctx.applicationContext
        if (!PrinterPrefs(app).bool("notifPrint", true)) return
        running?.cancel()
        running = scope.launch { watch(app, ip, label) }
    }

    /** Problème signalé par l'état BJNP (libellés Canon non documentés : recherche par mots-clés). */
    fun problem(st: String, det: String): String? {
        val d = det.lowercase(); val s = st.lowercase()
        return when {
            "jam" in d -> "bourrage papier"
            ("paper" in d || "media" in d) && ("out" in d || "empty" in d || "no" in d) -> "plus de papier"
            "cover" in d || "open" in d -> "capot ouvert"
            "ink" in d && ("out" in d || "empty" in d || "low" in d) -> "encre à vérifier"
            "error" in s || "stop" in s -> det.ifBlank { "erreur" }
            else -> null
        }
    }

    private suspend fun watch(ctx: Context, ip: String, label: String) {
        val t0 = System.currentTimeMillis()
        val until = t0 + 15 * 60_000L
        var seen = false; var fails = 0; var last: String? = null
        delay(3000)
        while (System.currentTimeMillis() < until) {
            val xml = runCatching { Bjnp.status(ip) }.getOrNull()
            if (xml == null) {
                if (++fails >= 5) {
                    Notif.show(ctx, Notif.ALERT, "Imprimante injoignable", "Éteinte ou hors du Wi-Fi ? L'impression n'a peut-être pas abouti.", screen = Screen.Home)
                    return
                }
                delay(3000); continue
            }
            fails = 0
            val st = Bjnp.tag(xml, "ivec:status")
            val det = Bjnp.tag(xml, "ivec:status_detail")
            val err = problem(st, det)
            if (err != null && err != last) {
                Notif.show(ctx, Notif.ALERT, "Imprimante : $err", "Corrigez, puis appuyez sur OK / Reprise sur l'imprimante.", screen = Screen.Queue)
            }
            last = err
            val busy = st.lowercase().let { "print" in it || "busy" in it || "process" in it }
            if (busy) seen = true
            else if (err == null && (seen || System.currentTimeMillis() - t0 > 60_000)) {
                Notif.show(ctx, Notif.JOB, "Impression terminée", label, screen = Screen.Home)
                return
            }
            delay(3000)
        }
    }
}

/** Entretien préventif : petite page de couleurs imprimée après N jours sans impression. */
object KeepFresh {
    fun enabled(p: PrinterPrefs) = p.bool("keepFresh", false)
    fun days(p: PrinterPrefs) = p.int("keepDays", 7)

    /** A4 à 150 dpi : 4 bandes C, M, J, N et un dégradé (très peu d'encre). */
    fun page(): Bitmap {
        val w = 1240; val h = 1754
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cols = listOf(Color.CYAN, Color.MAGENTA, Color.YELLOW, Color.BLACK)
        val bw = 140f; val bh = 40f; val x0 = 120f; val y0 = 150f
        cols.forEachIndexed { i, col ->
            p.color = col
            c.drawRect(x0 + i * (bw + 30f), y0, x0 + i * (bw + 30f) + bw, y0 + bh, p)
        }
        for (i in 0 until 20) {
            p.color = Color.rgb(255 - i * 12, 255 - i * 6, 255 - i * 3)
            c.drawRect(x0 + i * 34f, y0 + 70f, x0 + i * 34f + 34f, y0 + 90f, p)
        }
        p.color = Color.DKGRAY; p.textSize = 28f
        c.drawText("Entretien préventif — " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE).format(java.util.Date()), x0, y0 - 30f, p)
        return b
    }

    /** Appelé par WatchWorker ; true si une page est partie. */
    suspend fun maybe(ctx: Context, p: PrinterPrefs): Boolean {
        if (!enabled(p) || !Gutenprint.available || p.lastPrint == 0L) return false
        val idle = (System.currentTimeMillis() - p.lastPrint) / (24 * 3600 * 1000L)
        if (idle < days(p)) return false
        if (!portOpen(p.ip, 80)) return false   // imprimante éteinte : on réessaiera
        val f = File(ctx.cacheDir, "keep.png")
        withContext(Dispatchers.IO) { f.outputStream().use { page().compress(Bitmap.CompressFormat.PNG, 100, it) } }
        // Papier ordinaire, qualité par défaut, A4 : réglages photo éventuels ignorés.
        val sel = p.gpSel - "MediaType" - "Resolution" + ("PageSize" to "A4") + ("PrintingMode" to "Color")
        try {
            Gutenprint.print(ctx, p.ip, Uri.fromFile(f), "image/png", sel, borderless = false, fill = false, dpi = 150,
                truePage = true, job = Gutenprint.Job(orient = Orient.Portrait)) { }
        } finally { f.delete() }
        markPrint(ctx)
        Notif.show(ctx, Notif.TOOL, "Entretien préventif", "Page de couleurs imprimée après $idle jours sans impression.", screen = Screen.Maintenance)
        return true
    }
}
