@file:OptIn(ExperimentalMaterial3Api::class)

package be.canonhub

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.print.PrintManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.print.PrintHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

// ---------- Numérisation ----------

@Composable
fun ScanOptions(
    area: Area, onArea: (Area) -> Unit, dpi: Int, onDpi: (Int) -> Unit, color: Boolean, onColor: (Boolean) -> Unit,
    cardLabel: String = "Carte",
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Area.entries.forEach { a ->
                FilterChip(selected = area == a, onClick = { onArea(a) }, label = { Text(if (a == Area.Card) cardLabel else a.label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(75, 150, 300, 600).forEach { d ->
                FilterChip(selected = dpi == d, onClick = { onDpi(d) }, label = { Text("$d dpi") })
            }
        }
        ColorChips(color, onColor)
        if (area != Area.A4) Text("Placez le document contre le coin repère de la vitre.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun FilterChips(value: Filter, onChange: (Filter) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Filter.entries.forEach { f ->
            FilterChip(selected = value == f, onClick = { onChange(f) }, label = { Text(f.label) })
        }
    }
}

@Composable
fun ScanScreen(m: Modifier, ip: String) {
    val ctx = LocalContext.current
    val scope = keepScope("Scan")
    val prefs0 = remember { PrinterPrefs(ctx) }
    var area by keep("Scan.area") { mutableStateOf(Area.A4) }
    var dpi by keep("Scan.dpi") { mutableIntStateOf(300) }
    var color by keep("Scan.color") { mutableStateOf(true) }
    var crop by keep("Scan.crop") { mutableStateOf(false) }
    var straight by keep("Scan.straight") { mutableStateOf(prefs0.bool("scanStraight", false)) }
    var multi by keep("Scan.multi") { mutableStateOf(prefs0.bool("scanMulti", false)) }
    var count by keep("Scan.count") { mutableIntStateOf(prefs0.int("scanCount", 0)) }
    var check by keep("Scan.check") { mutableStateOf(prefs0.bool("scanCheck", false)) }
    var skipBlank by keep("Scan.skipBlank") { mutableStateOf(prefs0.bool("scanSkipBlank", false)) }
    var book by keep("Scan.book") { mutableStateOf(prefs0.bool("scanBook", false)) }
    var bookCurve by keep("Scan.bookCurve") { mutableStateOf(prefs0.bool("scanBookCurve", true)) }
    var separate by keep("Scan.separate") { mutableStateOf(false) }
    var type by keep("Scan.type") { mutableStateOf(runCatching { OutType.valueOf(prefs0.str("scanType", "PDF")) }.getOrDefault(OutType.PDF)) }
    var quality by keep("Scan.quality") { mutableIntStateOf(prefs0.int("scanQ", 85)) }
    var nameTpl by keep("Scan.nameTpl") { mutableStateOf(prefs0.str("scanName", Output.DEFAULT_NAME)) }
    var protect by keep("Scan.protect") { mutableStateOf(false) }
    var password by keep("Scan.password") { mutableStateOf("") }
    var estimate by keep("Scan.estimate") { mutableStateOf<String?>(null) }
    var preset by keep("Scan.preset") { mutableStateOf<Preset?>(null) }
    var filt by keep("Scan.filt") { mutableStateOf(Filter.None) }
    var fix by keep("Scan.fix") { mutableStateOf(Fix()) }
    var bright by keep("Scan.bright") { mutableFloatStateOf(0f) }
    var contrast by keep("Scan.contrast") { mutableFloatStateOf(1f) }
    var busy by keep("Scan.busy") { mutableStateOf(false) }
    KeepAwake(busy)
    var msg by keep("Scan.msg") { mutableStateOf("") }
    var pages by keep("Scan.pages") { mutableStateOf<List<Page>>(emptyList()) }
    var sel by keep("Scan.sel") { mutableIntStateOf(0) }
    var preview by keep("Scan.preview") { mutableStateOf<Bitmap?>(null) }
    var progress by keep("Scan.progress") { mutableFloatStateOf(0f) }
    var job by keep("Scan.job") { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var ocrPdf by keep("Scan.ocrPdf") { mutableStateOf(false) }
    var ocrText by keep("Scan.ocrText") { mutableStateOf<String?>(null) }
    var out by keep("Scan.out") { mutableStateOf(OutFmt()) }
    var detected by keep("Scan.detected") { mutableStateOf<String?>(null) }
    var askInterleave by keep("Scan.askInterleave") { mutableStateOf(false) }
    var plan by keep("Scan.plan") { mutableStateOf<SavePlan?>(null) }
    var cropIdx by keep("Scan.cropIdx") { mutableStateOf<Int?>(null) }
    val target = out.target()
    val cur = pages.getOrNull(sel.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))

    LaunchedEffect(cur, crop, straight, filt, bright, contrast, fix) {
        val p = cur
        withContext(Dispatchers.Default) {
            val dec = p?.let { Images.decode(it.bytes, 1200) }
            val pv = p?.let { Images.process(it.bytes, 1200, crop, bright, contrast, filt, it.rot, straight, fix, it.crop) }
            preview = pv
            detected = if (p == null || dec == null || pv == null) null else {
                val (w, h) = Formats.physical(p.bytes, p.dpi, pv, dec.width)
                Formats.detect(w, h)
            }
        }
    }

    fun bounds(p: Page): Pair<Int, Int> {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size, o)
        return o.outWidth to o.outHeight
    }

    // Poids estimé : recalculé après une courte pause (curseur de qualité).
    LaunchedEffect(preview, type, quality, pages.size, target, ocrPdf, separate) {
        kotlinx.coroutines.delay(250)
        val pv = preview; val p = cur
        estimate = if (pv == null || p == null) null else withContext(Dispatchers.Default) {
            runCatching {
                val (ow, oh) = bounds(p)
                val k = Images.sampleFor(ow, oh, 1200).toFloat() / Images.sampleFor(ow, oh, 3508)
                val fullPx = if (target != null) {
                    val (w, h) = Formats.fit(pv.width, pv.height, target)
                    (w * 300f / 2.54f).toLong() * (h * 300f / 2.54f).toLong()
                } else (pv.width * k).toLong() * (pv.height * k).toLong()
                val one = Output.estimatePage(pv, fullPx, type, quality, ocrPdf)
                val files = if (separate || !type.multi) pages.size else 1
                "≈ ${SizeEst.label(one * pages.size)}" + if (files > 1) " · $files fichiers" else ""
            }.getOrNull()
        }
    }

    fun proc(p: Page, max: Int) = Images.process(p.bytes, max, crop, bright, contrast, filt, p.rot, straight, fix, p.crop)
    fun full(p: Page) = proc(p, 3508)

    /** Résolution réelle de l'image traitée (le décodage peut réduire). */
    fun effDpi(p: Page): Int {
        val (ow, oh) = bounds(p)
        return (p.dpi / Images.sampleFor(ow, oh, 3508)).coerceAtLeast(1)
    }

    val drv = rememberDriver(prefs0, true)

    /** Feuille A4 prête à imprimer : taille choisie, sinon taille réelle si l'image est plus petite qu'un A4. */
    fun sheetOf(p: Page, b: Bitmap): Bitmap {
        target?.let { return Formats.onA4(b, it) }
        val d = effDpi(p).toFloat()
        val wCm = b.width / d * 2.54f; val hCm = b.height / d * 2.54f
        return if (minOf(wCm, hCm) < 20f && maxOf(wCm, hCm) < 28.5f) Formats.onA4(b, wCm to hCm) else b
    }

    /** Impression : pilote intégré (voie des copies) si disponible, sinon fenêtre Android. */
    suspend fun printPages(): String {
        val route = prefs0.copyRoute.let { if (it == Route.Driver && !Gutenprint.available) Route.Android else it }
        val gpDpi = when (prefs0.copyQuality) { Quality.Draft -> 150; Quality.Standard -> 200; Quality.High -> 300 }
        val f = File(ctx.cacheDir, "scan.pdf")
        // Une feuille à la fois : peu de mémoire même avec beaucoup de pages.
        val n = withContext(Dispatchers.Default) {
            val doc = android.graphics.pdf.PdfDocument()
            var k = 0
            for (p in pages) {
                val b = full(p) ?: continue
                val sh = sheetOf(p, b)
                CopyLayout.addPdfPage(doc, sh, ++k, route != Route.Driver)
                if (sh !== b) sh.recycle()
            }
            f.outputStream().use { doc.writeTo(it) }
            doc.close()
            k
        }
        if (n == 0) throw IOException("image illisible")
        val u = Uri.fromFile(f)
        if (route == Route.Driver && ip.isNotBlank()) {
            return try {
                driverFile(ctx, ip, drv, u, "application/pdf", color, 1, gpDpi, colorFix = true) { msg = it }
            } catch (e: Exception) {
                androidPrint(ctx, u, "application/pdf")
                "Pilote intégré : échec (${e.message}). Fenêtre Android ouverte."
            }
        }
        androidPrint(ctx, u, "application/pdf")
        return "Fenêtre d'impression ouverte."
    }

    fun move(d: Int) {
        val i = sel; val j = i + d
        if (i !in pages.indices || j !in pages.indices) return
        val l = pages.toMutableList(); val t = l[i]; l[i] = l[j]; l[j] = t
        pages = l; sel = j
    }

    fun applyPreset(pr: Preset) {
        preset = pr; area = Area.A4; color = true; bright = 0f; contrast = 1f
        when (pr) {
            Preset.Photos -> { dpi = 300; multi = true; straight = true; crop = false; filt = Filter.None; fix = Fix(Enhance.Mode.Auto, dust = true); type = OutType.JPEG; quality = 95 }
            Preset.Document -> { dpi = 300; multi = false; straight = true; crop = true; filt = Filter.None; fix = Fix(Enhance.Mode.Document); type = OutType.PDF; quality = 80 }
            Preset.Archive -> { dpi = 300; multi = false; straight = true; crop = false; filt = Filter.None; fix = Fix(); type = OutType.TIFF }
            Preset.Fast -> { dpi = 150; multi = false; straight = false; crop = false; filt = Filter.None; fix = Fix(); type = OutType.PDF; quality = 70 }
        }
        prefs0.setBool("scanMulti", multi); prefs0.setBool("scanStraight", straight)
        prefs0.setStr("scanType", type.name); prefs0.setInt("scanQ", quality)
    }

    val snack = LocalSnack.current
    val appScope = LocalAppScope.current
    val splitAsk = remember { SplitAsk() }
    SplitDialog(splitAsk)
    fun work(label: String, block: suspend () -> String) {
        job = scope.launch {
            busy = true; msg = label; progress = 0f
            val r = try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                "Annulé."
            } catch (e: Exception) {
                "Échec : ${e.message}"
            }
            Results.put("Scan", r)
            busy = false; job = null; msg = ""
            if (r.isNotEmpty()) scope.launch {
                // Échec : accès direct au diagnostic.
                val act = snack.showSnackbar(r, if (isFailure(r)) "Diagnostic" else null)
                if (act == androidx.compose.material3.SnackbarResult.ActionPerformed) Nav.go(Screen.Diag)
            }
        }
    }

    /** Documents posés sur la vitre ; [all] : garder aussi un document seul (recadré, redressé). */
    suspend fun splitPage(p: Page, all: Boolean, expected: Int = 0): List<Page> {
        val (b, d, docs) = withContext(Dispatchers.Default) {
            val (ow, oh) = bounds(p)
            val b = Images.decode(p.bytes, 4000)?.let { Images.rotate(it, p.rot) } ?: throw IOException("image illisible")
            val origW = if (p.rot % 180 == 0) ow else oh
            val d = (p.dpi * b.width / origW.coerceAtLeast(1)).coerceAtLeast(1)
            Triple(b, d, Images.documents(b, expected))
        }
        // Numérisation multi-documents : cadres à ajuster si moins que prévu (ou toujours, si demandé).
        val kept = if (all) splitAsk.review(b, d, expected, docs, check) ?: throw kotlinx.coroutines.CancellationException("repositionner") else docs
        return withContext(Dispatchers.Default) { (if (all || kept.size >= 2) kept else emptyList()).map { Page(Images.jpeg(it, 92), d) } }
    }

    /** Écrit un groupe de pages dans le type choisi ; renvoie le texte OCR éventuel. */
    suspend fun writeGroup(g: List<Page>, o: java.io.OutputStream, t: OutType): String {
        val text = StringBuilder()
        fun outBmp(p: Page): Bitmap {
            val src = full(p) ?: throw IOException("image illisible")
            return target?.let { Formats.resize(src, it) } ?: src
        }
        when (t) {
            OutType.PDF -> {
                val pdf = PdfOut(o, if (protect) password else null)
                for (p in g) {
                    val b = outBmp(p)
                    val (pw, ph) = if (target == null) 595f to 842f else {
                        val (w, h) = Formats.fit(b.width, b.height, target)
                        w * 72f / 2.54f to h * 72f / 2.54f
                    }
                    val sc = minOf(pw / b.width, ph / b.height)
                    val dw = b.width * sc; val dh = b.height * sc; val x = (pw - dw) / 2
                    val lines: List<PdfOut.Line> = if (!ocrPdf) emptyList() else runCatching { Ocr.read(b) }.getOrNull()?.let { tx ->
                        text.append(tx.text).append('\n')
                        tx.textBlocks.flatMap { it.lines }.mapNotNull { ln ->
                            val r = ln.boundingBox ?: return@mapNotNull null
                            val h = r.height() * sc
                            if (h <= 0f || ln.text.isBlank()) null
                            else PdfOut.Line(ln.text, x + r.left * sc, r.bottom * sc - h * 0.15f, h * 0.85f, r.width() * sc)
                        }
                    } ?: emptyList()
                    pdf.page(pw, ph, Images.jpeg(b, quality), b.width, b.height, x, 0f, dw, dh, lines)
                }
                pdf.close()
            }
            OutType.TIFF -> Tiff.write(o, g.size) { k -> Output.tiffPage(outBmp(g[k]), if (target != null) 300 else effDpi(g[k])) }
            else -> o.write(Output.encode(outBmp(g[0]), t, quality))
        }
        return text.toString()
    }

    /** Enregistre toutes les pages ; un fichier par page si demandé ou si le type est mono-page. */
    suspend fun saveAll(folder: String? = null, base: String? = null): List<Uri> = withContext(Dispatchers.IO) {
        val t = type
        if (t == OutType.PDF && protect && password.isEmpty()) throw IOException("mot de passe vide")
        val b0 = base?.takeIf { it.isNotBlank() } ?: Output.name(nameTpl)
        val groups = if (separate || !t.multi) pages.map { listOf(it) } else listOf(pages)
        groups.mapIndexed { i, g ->
            val n = if (groups.size > 1) "${b0}_${i + 1}" else b0
            var txt = ""
            val u = Output.save(ctx, t, folder, n) { o -> txt = writeGroup(g, o, t) }
            if (txt.isNotBlank()) OcrIndex.put(ctx, u, txt)
            u
        }
    }

    fun savedMsg(n: Int) = "$n fichier(s) ${type.label} enregistré(s) (Documents)."

    /** Classement local : OCR de la 1re page sur le téléphone, puis mots-clés. */
    suspend fun analyze(): Classify.Guess {
        val b = withContext(Dispatchers.Default) { proc(pages[0], 2480) } ?: throw IOException("image illisible")
        val txt = runCatching { Ocr.read(b).text }.getOrDefault("")
        return Classify.guess(txt)
    }

    /** Fenêtre d'enregistrement : type de document proposé par l'OCR si le classement auto est actif. */
    fun askSave() {
        if (prefs0.autoClass) work("Analyse du document…") { plan = SavePlan(analyze()); "" }
        else plan = SavePlan(Classify.Guess(DocType.Other, null, null))
    }

    // Bouton principal et enregistrement fixés en bas.
    ActionScreen(m, bottom = {
        if (busy) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (progress > 0f) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f))
                    Text(" ${(progress * 100).toInt()} %")
                } else {
                    LinearProgressIndicator(Modifier.weight(1f))
                }
                androidx.compose.material3.TextButton(onClick = { job?.cancel() }) { Text("Annuler") }
            }
        }
        if (busy) StepChips(msg)
        if (busy && msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall)
        // Accès direct à l'enregistrement (sans descendre jusqu'aux réglages).
        if (pages.isNotEmpty() && !busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(modifier = Modifier.weight(1f), onClick = { askSave() }) {
                    Icon(Icons.Filled.Save, null); Text("  Enregistrer (${type.label})")
                }
                OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                    work("Préparation…") { Output.shareAll(ctx, saveAll(), type.mime); "" }
                }) { Text("Partager") }
            }
        }
        BigButton(
            if (pages.isEmpty()) "Numériser" else "Ajouter une page (${pages.size + 1})",
            Icons.Filled.DocumentScanner, Brand.Scan, busy = busy,
        ) {
            work("Numérisation en cours…") {
                // 600 dpi et plus, plusieurs documents : prénumérisation rapide, puis seule la zone utile.
                val zone = if (multi && !book && dpi >= 600 && area == Area.A4) {
                    msg = "Prénumérisation…"
                    ScanFast.zone(ctx, ip, count).also { msg = "Numérisation (${it.label})…" }
                } else area
                val b = ScanService.keep(ctx) { Escl.scan(ip, dpi, color, zone) { progress = it } }
                PrinterPrefs(ctx).bump("scans")
                val pg = Page(b, dpi)
                if (book) {
                    msg = "Séparation des pages…"
                    val parts = withContext(Dispatchers.Default) {
                        val bmp = Images.decode(b, 6000) ?: throw IOException("image illisible")
                        val d = (dpi * bmp.width / bounds(pg).first.coerceAtLeast(1)).coerceAtLeast(1)
                        Book.split(bmp, Book.Opts(curve = bookCurve)).map { Page(Images.jpeg(it, 92), d) }
                    }
                    pages = pages + parts
                    sel = pages.size - parts.size
                    return@work "2 pages séparées (${pages.size} au total)."
                }
                if (skipBlank && withContext(Dispatchers.Default) { Images.decode(b, 800)?.let { Images.isBlank(it) } == true }) {
                    return@work "Page blanche ignorée."
                }
                if (multi) {
                    msg = "Recherche des documents…"
                    val parts = splitPage(pg, all = true, expected = count)
                    if (parts.isNotEmpty()) {
                        pages = pages + parts
                        sel = pages.size - parts.size
                        if (parts.size > 1) separate = true
                        return@work if (parts.size > 1) "${parts.size} documents détectés : un fichier chacun." else "1 document détecté, recadré et redressé."
                    }
                }
                pages = pages + pg
                sel = pages.size - 1
                "${pages.size} page(s) numérisée(s)."
            }
        }
    }) {
        Hero(
            "Numériser",
            if (pages.isEmpty()) "${area.label} · $dpi dpi · ${if (color) "Couleur" else "Gris"}" else "${pages.size} page(s) prête(s)",
            Icons.Filled.DocumentScanner, Brand.Scan,
        )
        Section("Numérisation", Icons.Filled.DocumentScanner, accent = Brand.Scan[0], trailing = { HelpButton("scan") }) {
            Text("Réglage rapide", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Preset.entries.forEach { pr ->
                    FilterChip(selected = preset == pr, onClick = { applyPreset(pr) }, label = { Text(pr.label) })
                }
            }
            ScanOptions(area, { area = it; preset = null }, dpi, { dpi = it; preset = null }, color, { color = it; preset = null })
            Switcher("Détecter plusieurs documents", multi, "Photos, cartes, tickets espacés d'au moins 5 mm : un fichier chacun, redressé.") {
                multi = it; prefs0.setBool("scanMulti", it)
                if (it) { book = false; prefs0.setBool("scanBook", false) }
            }
            if (multi) DocCount(count, check, { check = it; prefs0.setBool("scanCheck", it) }) { count = it; prefs0.setInt("scanCount", it) }
            Switcher("Ignorer les pages blanches", skipBlank, "Une page vide n'est pas ajoutée.") {
                skipBlank = it; prefs0.setBool("scanSkipBlank", it)
            }
            Switcher("Livre ouvert (double page)", book, "Deux pages séparées au pli ; ombre du pli et doigts dans les marges effacés.") {
                book = it; prefs0.setBool("scanBook", it)
                if (it) { multi = false; prefs0.setBool("scanMulti", false) }
            }
            if (book) Switcher("Atténuer la courbure", bookCurve, "Expérimental : élargit le texte tassé près du pli.") {
                bookCurve = it; prefs0.setBool("scanBookCurve", it)
            }
        }
        if (pages.isEmpty() && !busy) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(96.dp).background(MaterialTheme.colorScheme.primaryContainer, androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) { Icon(Icons.Filled.DocumentScanner, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(48.dp)) }
                Text("Prêt à numériser", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Document face contre la vitre, coin repère en haut à gauche.\n75 dpi = aperçu rapide.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }

        if (pages.isNotEmpty()) {
            preview?.let {
                Card(
                    shape = MaterialTheme.shapes.large,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) { Image(it.asImageBitmap(), "Aperçu", Modifier.fillMaxWidth()) }
            }
            Section("Pages", sub = "Page ${sel + 1} sur ${pages.size} · touchez une vignette") {
                PageStrip(pages, sel, onMove = { a, b ->
                    pages = pages.toMutableList().apply { add(b, removeAt(a)) }; sel = b
                }) { sel = it }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    IconButton(enabled = !busy && sel > 0, onClick = { move(-1) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Déplacer vers la gauche")
                    }
                    IconButton(enabled = !busy && sel < pages.size - 1, onClick = { move(1) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Déplacer vers la droite")
                    }
                    IconButton(enabled = !busy, onClick = {
                        pages = pages.toMutableList().also { l -> l[sel] = l[sel].rotated() }
                    }) { Icon(Icons.Filled.Refresh, "Tourner d'un quart de tour") }
                    IconButton(enabled = !busy, onClick = { cropIdx = sel }) {
                        Icon(Icons.Filled.Crop, "Choisir la zone", tint = if (cur?.crop != null) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current)
                    }
                    IconButton(enabled = !busy, onClick = {
                        val before = pages; val bs = sel
                        pages = pages.toMutableList().also { l -> l.removeAt(sel) }
                        sel = sel.coerceAtMost((pages.size - 1).coerceAtLeast(0))
                        undoable(appScope, snack, "Page ${bs + 1} supprimée", onUndo = { pages = before; sel = bs })
                    }) { Icon(Icons.Filled.Delete, "Supprimer la page") }
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    androidx.compose.material3.TextButton(enabled = !busy, onClick = {
                        val before = pages; val bs = sel; val sep = separate
                        pages = emptyList(); sel = 0; msg = ""; separate = false
                        undoable(appScope, snack, "${before.size} page(s) effacée(s)", onUndo = { pages = before; sel = bs; separate = sep })
                    }) { Text("Tout effacer") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                        work("Recherche des documents…") {
                            val parts = splitPage(pages[sel], all = false)
                            if (parts.isEmpty()) "Moins de deux documents détectés : espacez-les d'au moins 5 mm."
                            else {
                                pages = pages.toMutableList().also { l -> l.removeAt(sel); l.addAll(sel, parts) }
                                separate = true
                                "${parts.size} documents séparés."
                            }
                        }
                    }) { Text("Séparer les documents") }
                    OutlinedButton(
                        enabled = !busy && pages.size >= 2 && pages.size % 2 == 0,
                        modifier = Modifier.weight(1f),
                        onClick = { askInterleave = true },
                    ) { Text("Intercaler R/V") }
                }
            }
            if (UiPrefs.expert) Section("Retouche", sub = "S'applique à toutes les pages") {
                Toggle("Redresser automatiquement", straight) { straight = it; prefs0.setBool("scanStraight", it) }
                Toggle("Recadrer les marges", crop) { crop = it }
                FixPicker(fix) { fix = it }
                Text("Filtre", style = MaterialTheme.typography.labelLarge)
                FilterChips(filt) { filt = it }
                if (filt == Filter.Doc || filt == Filter.BW) Hint("Fond blanchi, ombres et papier jauni supprimés : économise l'encre.")
                Text("Luminosité ${bright.toInt()}", style = MaterialTheme.typography.labelLarge)
                Slider(value = bright, onValueChange = { bright = it }, valueRange = -80f..80f)
                Text("Contraste ${"%.1f".format(contrast)}", style = MaterialTheme.typography.labelLarge)
                Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.5f..2f)
                FormatPicker(out, { out = it }, detected)
            }
            Section("Enregistrer et partager") {
                OptChips("Type de fichier", OutType.entries, type, { it.label }) { type = it; prefs0.setStr("scanType", it.name) }
                Hint(type.sub)
                if (type.lossy) {
                    Text("Qualité $quality %", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = quality.toFloat(), valueRange = 40f..100f, steps = 11,
                        onValueChange = { quality = it.toInt() }, onValueChangeFinished = { prefs0.setInt("scanQ", quality) },
                    )
                }
                if (type == OutType.PDF) {
                    Toggle("Texte cherchable (OCR)", ocrPdf) { ocrPdf = it }
                    if (UiPrefs.expert) Toggle("Protéger par mot de passe", protect) { protect = it }
                    if (protect) androidx.compose.material3.OutlinedTextField(
                        password, { password = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Mot de passe d'ouverture") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    )
                }
                if (type.multi && pages.size > 1) Toggle("Un fichier par page", separate) { separate = it }
                if (UiPrefs.expert) androidx.compose.material3.OutlinedTextField(
                    nameTpl, { nameTpl = it; prefs0.setStr("scanName", it) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Nom du fichier") }, supportingText = { Text("Variables : {date} {heure}") },
                )
                Text(
                    "Poids estimé : ${estimate ?: "calcul…"}",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy, modifier = Modifier.weight(1f), onClick = { askSave() }) { Text("Enregistrer") }
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                        work("Préparation…") { Output.shareAll(ctx, saveAll(), type.mime); "" }
                    }) { Text("Partager") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                        work("Préparation de l'impression…") { printPages() }
                    }) { Text("Imprimer") }
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                        work("Lecture du texte…") {
                            val txt = withContext(Dispatchers.Default) {
                                pages.mapNotNull { p -> proc(p, 2480) }
                            }.map { Ocr.read(it).text }.joinToString("\n\n")
                            ocrText = txt
                            if (txt.isBlank()) "Aucun texte détecté." else ""
                        }
                    }) { Text("Extraire le texte") }
                }
            }
        }
        cropIdx?.let { ci ->
            pages.getOrNull(ci)?.let { p ->
                val (ow, oh) = bounds(p)
                val cm = 2.54f / p.dpi
                val full = if (p.rot % 180 == 0) ow * cm to oh * cm else oh * cm to ow * cm
                CropDialog(
                    p.crop, full, out, { out = it },
                    load = { Images.decode(p.bytes, 1400)?.let { Images.rotate(it, p.rot) } },
                    onDone = { c -> pages = pages.toMutableList().also { l -> l[ci] = p.withCrop(c) }; cropIdx = null },
                    onCancel = { cropIdx = null },
                )
            } ?: run { cropIdx = null }
        }
        plan?.let { pl ->
            SaveDocDialog(pl.guess, type, onDismiss = { plan = null }) { t, dt, n ->
                plan = null
                type = t; prefs0.setStr("scanType", t.name)
                work(if (ocrPdf && t == OutType.PDF) "Création du PDF (OCR)…" else "Enregistrement…") {
                    val c = saveAll(dt?.folder, n).size
                    if (dt != null) "Classé dans ${dt.label} : $n" + (if (c > 1) " ($c fichiers)" else "") else savedMsg(c)
                }
            }
        }
        if (askInterleave) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { askInterleave = false },
                title = { Text("Intercaler recto/verso") },
                text = { Text("Première moitié = rectos, seconde moitié = versos. Les versos ont-ils été numérisés dans l'ordre inverse (pile retournée) ?") },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { pages = interleave(pages, true); sel = 0; askInterleave = false }) { Text("Ordre inverse") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { pages = interleave(pages, false); sel = 0; askInterleave = false }) { Text("Même ordre") }
                },
            )
        }
        ocrText?.let { t ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { ocrText = null },
                title = { Text("Texte reconnu") },
                text = {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(t, modifier = Modifier.verticalScroll(rememberScrollState()))
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("OCR", t))
                        ocrText = null
                    }) { Text("Copier") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        ctx.startActivity(
                            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Partager"),
                        )
                    }) { Text("Partager") }
                },
            )
        }
    }
}

/** Choix des corrections automatiques (scan et copie). */
@Composable
fun FixPicker(fix: Fix, onChange: (Fix) -> Unit) {
    OptChips("Correction auto", Enhance.Mode.entries, fix.mode, { it.label }) { m ->
        val old = m == Enhance.Mode.Faded || m == Enhance.Mode.OldBw
        onChange(fix.copy(mode = m, dust = fix.dust || old))
    }
    if (fix.mode.hint.isNotEmpty()) Hint(fix.mode.hint)
    Toggle("Dépoussiérer (taches, poussières)", fix.dust) { onChange(fix.copy(dust = it)) }
    Toggle("Accentuer la netteté", fix.sharp) { onChange(fix.copy(sharp = it)) }
}

/** Enregistrement en attente de validation du classement. */
class SavePlan(val guess: Classify.Guess)

/** Rectos (1re moitié) et versos (2e moitié) remis dans l'ordre r1, v1, r2, v2… */
fun interleave(l: List<Page>, reverse: Boolean): List<Page> {
    val h = l.size / 2
    val r = l.take(h)
    val v = l.drop(h).let { if (reverse) it.reversed() else it }
    return r.indices.flatMap { listOf(r[it], v[it]) } + l.drop(2 * h)
}

/** Vignettes des pages numérisées ; la page choisie est encadrée. */
@Composable
fun PageStrip(pages: List<Page>, sel: Int, onMove: ((Int, Int) -> Unit)? = null, onSelect: (Int) -> Unit) {
    // Appui long puis glisser : réordonne les pages.
    var drag by remember { mutableIntStateOf(-1) }
    var dx by remember { mutableFloatStateOf(0f) }
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(pages.size) { i ->
            val p = pages[i]
            val th by androidx.compose.runtime.produceState<Bitmap?>(null, p) {
                value = withContext(Dispatchers.Default) { Images.decode(p.bytes, 240)?.let { Images.rotate(it, p.rot) } }
            }
            val on = i == sel
            val moving = drag == i
            Column(
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                modifier = Modifier
                    .zIndex(if (moving) 1f else 0f)
                    .graphicsLayer {
                        if (moving) { translationX = dx; scaleX = 1.08f; scaleY = 1.08f; shadowElevation = 12f }
                    }
                    .then(
                        if (onMove == null) Modifier else Modifier.pointerInput(i, pages.size) {
                            val step = (64 + 8).dp.toPx()
                            detectDragGesturesAfterLongPress(
                                onDragStart = { drag = i; dx = 0f },
                                onDrag = { c, d -> c.consume(); dx += d.x },
                                onDragEnd = {
                                    val to = (i + kotlin.math.round(dx / step).toInt()).coerceIn(0, pages.size - 1)
                                    drag = -1; dx = 0f
                                    if (to != i) onMove(i, to)
                                },
                                onDragCancel = { drag = -1; dx = 0f },
                            )
                        },
                    )
                    .semantics {
                        if (onMove != null) customActions = listOfNotNull(
                            if (i > 0) CustomAccessibilityAction("Déplacer à gauche") { onMove(i, i - 1); true } else null,
                            if (i < pages.size - 1) CustomAccessibilityAction("Déplacer à droite") { onMove(i, i + 1); true } else null,
                        )
                    },
            ) {
                Card(
                    onClick = { onSelect(i) },
                    shape = MaterialTheme.shapes.small,
                    border = androidx.compose.foundation.BorderStroke(
                        if (on) 2.dp else 1.dp,
                        if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.size(64.dp, 88.dp).semantics { contentDescription = "Page ${i + 1}" + if (on) ", sélectionnée" else "" },
                ) {
                    th?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                        ?: Skeleton(Modifier.fillMaxSize())
                }
                Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (onMove != null && pages.size > 1) Hint("Appui long puis glisser pour réordonner.")
}
