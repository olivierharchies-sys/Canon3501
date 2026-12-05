@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package be.canonhub

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FilterBAndW
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.automirrored.filled.Input
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

// ---------- Pilote intégré : état partagé (Imprimer, Copier) ----------

/** Réglages du pilote Gutenprint (format, papier, qualité, alimentation), mémorisés. */
class DriverState(private val prefs: PrinterPrefs) {
    var sel by mutableStateOf(prefs.gpSel)
    var choices by mutableStateOf<Map<String, List<Gutenprint.Choice>>>(emptyMap())
    var err by mutableStateOf("")

    fun set(p: String, v: String) { sel = sel + (p to v); prefs.gpSel = sel }

    /** Valeur retenue : choix mémorisé s'il existe encore, sinon défaut du pilote. */
    fun cur(p: String): String? = choices[p]?.let { l ->
        sel[p]?.takeIf { v -> l.any { it.name == v } } ?: (l.firstOrNull { it.default } ?: l.firstOrNull())?.name
    }

    fun text(p: String): String? = cur(p)?.let { n -> choices[p]?.firstOrNull { it.name == n }?.text }

    /** Sélection envoyée, avec la couleur de l'appli imposée au pilote (moins d'encre couleur en N&B). */
    fun selFor(color: Boolean): Map<String, String> {
        val l = choices["PrintingMode"].orEmpty()
        val want = if (color) "Color" else "BW"
        return if (l.any { it.name == want }) sel + ("PrintingMode" to want) else sel
    }
}

@Composable
fun rememberDriver(prefs: PrinterPrefs, active: Boolean): DriverState {
    val ctx = LocalContext.current
    val d = remember { DriverState(prefs) }
    val sel = d.sel
    LaunchedEffect(active, sel) {
        if (!active || !Gutenprint.available) return@LaunchedEffect
        d.err = try {
            d.choices = Gutenprint.PARAMS.associate { (p, _) -> p to Gutenprint.choices(ctx, p, sel) }
            ""
        } catch (e: Exception) { "Pilote intégré indisponible : ${e.message}" }
    }
    return d
}

/** Liste déroulante d'un paramètre du pilote (masquée s'il n'en propose pas). */
@Composable
fun DriverPicker(d: DriverState, param: String, title: String, icon: ImageVector) {
    val l = d.choices[param].orEmpty()
    if (l.isNotEmpty()) Picker(title, icon, l.map { it.name to it.text }, d.cur(param)) { d.set(param, it) }
}

/** Imprime un fichier de feuilles A4 (copie, planche) en taille réelle par le pilote intégré. */
suspend fun driverFile(
    ctx: Context, ip: String, d: DriverState, uri: Uri, mime: String, color: Boolean, copies: Int, dpi: Int,
    truePage: Boolean = true,
    colorFix: Boolean = false,
    punch: Punch = Punch.None,
    onStep: (String) -> Unit,
): String {
    if (ip.isBlank()) throw IOException("adresse IP manquante")
    val r = Gutenprint.print(
        ctx, ip, uri, mime, d.selFor(color), borderless = false, fill = false, dpi = dpi,
        truePage = truePage, job = Gutenprint.Job(copies = copies, orient = Orient.Portrait, punch = punch), colorFix = colorFix, onStep = onStep,
    )
    markPrint(ctx)
    return r
}

/** Une feuille A4 (image) imprimée par le pilote intégré. */
suspend fun driverSheet(
    ctx: Context, ip: String, d: DriverState, bmp: Bitmap, color: Boolean, copies: Int, dpi: Int,
    truePage: Boolean = true,
    colorFix: Boolean = false,
    punch: Punch = Punch.None,
    onStep: (String) -> Unit,
): String {
    val f = File(ctx.cacheDir, "sheet-${System.currentTimeMillis()}.png")
    withContext(Dispatchers.IO) { f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    return try { driverFile(ctx, ip, d, Uri.fromFile(f), "image/png", color, copies, dpi, truePage, colorFix, punch, onStep) } finally { f.delete() }
}

// ---------- Document choisi ----------

class DocInfo(val name: String, val mime: String, val pages: Int, val thumb: Bitmap?, val wide: Boolean)

fun docInfo(ctx: Context, uri: Uri): DocInfo {
    val mime = ctx.contentResolver.getType(uri) ?: if (uri.path.orEmpty().endsWith(".pdf", true)) "application/pdf" else "image/*"
    val name = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "document"
    return if (mime == "application/pdf") runCatching {
        ctx.contentResolver.openFileDescriptor(uri, "r")!!.use { fd ->
            PdfRenderer(fd).use { r ->
                r.openPage(0).use { p ->
                    val s = 360f / maxOf(p.width, p.height)
                    val b = Bitmap.createBitmap((p.width * s).toInt().coerceAtLeast(1), (p.height * s).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    b.eraseColor(android.graphics.Color.WHITE)
                    p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    DocInfo(name, mime, r.pageCount, b, p.width > p.height)
                }
            }
        }
    }.getOrElse { DocInfo(name, mime, 0, null, false) } else runCatching {
        val raw = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val b = Images.decode(raw, 360)
        DocInfo(name, mime, 1, b, b != null && b.width > b.height)
    }.getOrElse { DocInfo(name, mime, 1, null, false) }
}

/** Carte du document : vignette, nom, pages ; ou zone « choisir un fichier ». */
@Composable
fun DocCard(info: DocInfo?, hasFile: Boolean, onPick: () -> Unit, onZoom: (() -> Unit)? = null, onClear: () -> Unit) {
    if (!hasFile) {
        val c = MaterialTheme.colorScheme.primary
        Box(
            Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(24.dp))
                .background(c.copy(alpha = 0.06f))
                .drawBehind {
                    drawRoundRect(c.copy(alpha = 0.6f), cornerRadius = CornerRadius(24.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))))
                }
                .clickable(onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.UploadFile, null, tint = c, modifier = Modifier.size(40.dp))
                Text("Choisir un document", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = c)
                Hint("PDF ou photo · ou « Partager » depuis une autre appli")
            }
        }
        return
    }
    Card(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(76.dp, 104.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .then(if (onZoom != null) Modifier.clickable(onClick = onZoom) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                val t = info?.thumb
                if (info == null) Skeleton(Modifier.fillMaxSize())
                else if (t != null) Image(t.asImageBitmap(), "Aperçu", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Icon(if (info?.mime == "application/pdf") Icons.Filled.PictureAsPdf else Icons.Filled.Photo, null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (info == null) Skeleton(Modifier.fillMaxWidth(0.7f).height(18.dp))
                else Text(info.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                info?.let {
                    Hint((if (it.mime == "application/pdf") "PDF" else "Image") + (if (it.pages > 0) " · ${it.pages} page${if (it.pages > 1) "s" else ""}" else "") +
                        (if (it.wide) " · paysage" else " · portrait"))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPick) { Text("Changer") }
                    if (onZoom != null) TextButton(onClick = onZoom) { Text("Aperçu") }
                }
            }
            IconButton(onClick = onClear) { Icon(Icons.Filled.Close, "Retirer") }
        }
    }
}

// ---------- Écran Imprimer ----------

fun routeIcon(r: Route): ImageVector = when (r) {
    Route.Driver -> Icons.Filled.Memory
    Route.Android -> Icons.Filled.Android
    Route.CanonApp -> Icons.AutoMirrored.Filled.OpenInNew
    Route.Ipp -> Icons.Filled.Wifi
}

fun qualityIcon(q: Quality): ImageVector = when (q) {
    Quality.Draft -> Icons.Filled.Speed
    Quality.Standard -> Icons.Filled.Description
    Quality.High -> Icons.Filled.HighQuality
}

fun orientIcon(o: Orient): ImageVector = when (o) {
    Orient.Auto -> Icons.Filled.ScreenRotation
    Orient.Portrait -> Icons.Filled.StayCurrentPortrait
    Orient.Landscape -> Icons.Filled.StayCurrentLandscape
}

@Composable
fun PrintScreen(
    m: Modifier, prefs: PrinterPrefs, ip: String, shared: Uri?,
    /** Retour à l'éditeur d'origine (calendrier) pour modifier le document. */
    onEdit: (() -> Unit)? = null, editLabel: String = "Modifier",
    clearShared: () -> Unit,
) {
    val ctx = LocalContext.current
    // Portée conservée : l'impression continue si l'on change d'onglet.
    val scope = keepScope("Print")
    val snack = LocalSnack.current
    val appScope = LocalAppScope.current
    var file by keep("Print.file") { mutableStateOf<Uri?>(null) }
    var editable by keep("Print.editable") { mutableStateOf(false) }
    LaunchedEffect(shared) { if (shared != null) { file = shared; editable = onEdit != null; clearShared() } }
    val info by produceState<DocInfo?>(null, file) {
        value = null
        value = file?.let { u -> withContext(Dispatchers.IO) { docInfo(ctx, u) } }
    }

    var route by keep("Print.route") { mutableStateOf(prefs.printRoute.let { if (it == Route.Driver && !Gutenprint.available) Route.Android else it }) }
    fun setRoute(r: Route) { route = r; prefs.printRoute = r }
    var opts by keep("Print.opts") { mutableStateOf(printOptsOf(prefs.printOpts)) }
    fun setOpts(o: PrintOpts) { opts = o; prefs.printOpts = o.save() }
    var copies by keep("Print.copies") { mutableIntStateOf(1) }
    var collate by keep("Print.collate") { mutableStateOf(true) }
    var range by keep("Print.range") { mutableStateOf("") }
    var reverse by keep("Print.reverse") { mutableStateOf(false) }
    var duplex by keep("Print.duplex") { mutableStateOf(false) }
    var versoRev by keep("Print.versoRev") { mutableStateOf(false) }
    var verso by keep("Print.verso") { mutableStateOf<File?>(null) }
    var versoOpts by keep("Print.versoOpts") { mutableStateOf<PrintOpts?>(null) }
    var busy by keep("Print.busy") { mutableStateOf(false) }
    var msg by keep("Print.msg") { mutableStateOf("") }
    val drv = rememberDriver(prefs, route == Route.Driver)
    var extras by keep("Print.extras") { mutableStateOf(Extras()) }
    var outF by keep("Print.outF") { mutableStateOf(OutFmt()) }
    var cropOpen by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    /** 0 = document, 1 = planche photos. */
    var mode by keep("Print.mode") { mutableIntStateOf(0) }
    var open by keep("Print.open") { mutableStateOf(setOf<String>()) }
    val jumps = remember { Jumps() }
    fun toggle(k: String) { open = if (k in open) open - k else open + k }
    fun jump(k: String) {
        open = open + k
        scope.launch { kotlinx.coroutines.delay(260); jumps.req(k).bringIntoView() }
    }

    // ----- Préréglages -----
    var saved by remember { mutableStateOf(PrintPresets.saved(prefs)) }
    var recent by remember { mutableStateOf(PrintPresets.recent(prefs)) }
    fun current(name: String = "") = PrintPreset(name, route, opts.save(), drv.sel, copies, duplex, extras.eco)
    fun applyPreset(p: PrintPreset) {
        setRoute(if (p.route == Route.Driver && !Gutenprint.available) Route.Android else p.route)
        setOpts(printOptsOf(p.opts))
        p.gp.forEach { (k, v) -> drv.set(k, v) }
        copies = p.copies.coerceIn(1, 99); duplex = p.duplex; extras = extras.copy(eco = p.eco)
        scope.launch { snack.showSnackbar("Préréglage appliqué : ${p.name.ifBlank { p.describe() }}") }
    }

    /** Pilote intégré : brouillon, N&B ou plusieurs pages par feuille passent d'abord par un PDF préparé. */
    suspend fun driverPrint(uri: Uri, mime: String, oneCopy: Boolean, o: PrintOpts = opts, rg0: String = range): String {
        if (ip.isBlank()) throw IOException("adresse IP manquante")
        val prep = o.quality == Quality.Draft || o.nUp > 1 || !o.color
        val r = if (oneCopy) "" else rg0
        val (u, mm, rest) = if (prep) {
            val f = withContext(Dispatchers.IO) { PrintPrep.prepare(ctx, uri, mime, o, r) }.first
            Triple(Uri.fromFile(f), "application/pdf", "")
        } else Triple(uri, mime, r)
        val dpi = when (o.quality) { Quality.Draft -> 150; Quality.Standard -> 200; Quality.High -> 300 }
        val job = (if (oneCopy) Gutenprint.Job(orient = o.orient)
            else Gutenprint.Job(copies, collate, rest, o.orient, reverse)).copy(punch = o.punch, punchBack = o.punchBack)
        val res = Gutenprint.print(ctx, ip, u, mm, drv.selFor(o.color), o.borderless, o.fill, dpi, truePage = o.actual, job = job, colorFix = true) { msg = it }
        markPrint(ctx)
        return res
    }

    /** Ouvre le fichier (préparé : format, brouillon, pages par feuille) dans l'appli Canon PRINT. */
    suspend fun toCanonPrint(uri: Uri, mime: String, o: PrintOpts = opts, rg0: String = range): String {
        val (u, mm) = if (PrintPrep.needsPrep(mime, o) || rg0.isNotBlank()) {
            val f = withContext(Dispatchers.IO) { PrintPrep.prepare(ctx, uri, mime, o, rg0) }.first
            androidx.core.content.FileProvider.getUriForFile(ctx, "be.canonhub.files", f) to "application/pdf"
        } else uri to mime
        val i = Intent(Intent.ACTION_SEND).setType(mm).putExtra(Intent.EXTRA_STREAM, u)
            .setPackage(CANON_PRINT).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            ctx.startActivity(i); markPrint(ctx)
            "Ouvert dans Canon PRINT : type de papier et qualité s'y règlent."
        } catch (e: android.content.ActivityNotFoundException) {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$CANON_PRINT")))
            "Canon PRINT n'est pas installée : page du Play Store ouverte."
        }
    }

    suspend fun output(uri: Uri, mime: String, oneCopy: Boolean = false, o: PrintOpts = opts, rg0: String = range): String = when (route) {
        Route.Driver -> try { driverPrint(uri, mime, oneCopy, o, rg0) } catch (e: Exception) {
            "Pilote intégré : échec (${e.message}). " + androidPrintOpts(ctx, uri, mime, o)
        }
        Route.Ipp -> try { directPrint(ctx, ip, uri, mime, if (oneCopy) 1 else copies, o.color) } catch (e: Exception) {
            "Impression directe refusée (${e.message}). " + androidPrintOpts(ctx, uri, mime, o)
        }
        Route.CanonApp -> toCanonPrint(uri, mime, o, rg0)
        Route.Android -> androidPrintOpts(ctx, uri, mime, o)
    }

    fun go(uri0: Uri) {
        val mime0 = ctx.contentResolver.getType(uri0) ?: info?.mime ?: "application/octet-stream"
        val name0 = info?.name ?: "document"
        // Réglage utilisé : proposé en « récent » et en raccourci.
        PrintPresets.pushRecent(prefs, current(current().describe()))
        recent = PrintPresets.recent(prefs)
        val summary = current().describe()
        scope.launch {
            busy = true; msg = "Préparation…"
            val jid = withContext(Dispatchers.IO) { runCatching { Journal.add(ctx, uri0, mime0, name0, summary) }.getOrNull() }
            msg = try {
                // Mise en page et ajouts : PDF préparé d'abord, puis imprimé tel quel.
                val x = extras.copy(size = if (extras.mode == Imposition.Normal && opts.nUp == 1) outF.target() else null)
                var uri = uri0; var mime = mime0; var o = opts; var rg = range
                if (x.active()) {
                    msg = "Mise en page…"
                    val (f, land) = withContext(Dispatchers.IO) { PrintPrep.prepare(ctx, uri0, mime0, opts, range, x) }
                    uri = Uri.fromFile(f); mime = "application/pdf"; rg = ""
                    o = opts.copy(
                        nUp = 1, fill = false, orient = if (land) Orient.Landscape else Orient.Portrait,
                        quality = if (opts.quality == Quality.Draft) Quality.Standard else opts.quality,
                    )
                }
                if (duplex && mime == "application/pdf" && route != Route.CanonApp) {
                    val (r, v) = withContext(Dispatchers.IO) {
                        Images.splitPdf(ctx, uri, true, false) to Images.splitPdf(ctx, uri, false, versoRev)
                    }
                    if (r == null) throw IOException("PDF illisible")
                    val s = output(Uri.fromFile(r), "application/pdf", oneCopy = true, o = o, rg0 = "")
                    verso = v; versoOpts = o
                    if (v == null) "$s Une seule page : pas de verso."
                    else "$s Recto imprimé ? Retournez la pile, remettez-la dans le bac, puis « Imprimer le verso »."
                } else output(uri, mime, o = o, rg0 = rg)
            } catch (e: Exception) { "Échec : ${e.message}" }
            jid?.let { id -> withContext(Dispatchers.IO) { Journal.finish(ctx, id, msg) } }
            busy = false
        }
    }

    // ----- Avant l'envoi : gros travail, imprimante hors ligne -----
    var confirmBig by remember { mutableStateOf<Uri?>(null) }
    var askLater by remember { mutableStateOf<Uri?>(null) }
    val live = LocalPrinter.current
    fun sheetsNow(): Int = Estimate.sheets(
        Estimate.pages(if (route == Route.Driver) range else "", info?.pages ?: 0), if (route == Route.Driver || route == Route.Ipp) copies else 1,
        if (extras.mode == Imposition.Normal) opts.nUp else 1, extras.mode, extras.poster, duplex,
    )
    fun later(uri0: Uri) {
        val mime0 = ctx.contentResolver.getType(uri0) ?: info?.mime ?: "application/pdf"
        val name0 = info?.name ?: "document"
        val pr = current(current().describe())
        scope.launch {
            msg = try {
                withContext(Dispatchers.IO) { Later.add(ctx, uri0, mime0, name0, pr, range) }
                "Mis en attente : impression dès que l'imprimante répond."
            } catch (e: Exception) { "Mise en attente impossible : ${e.message}" }
        }
    }
    fun request(uri0: Uri, checked: Boolean = false) {
        val big = sheetsNow() > 20 || (opts.quality == Quality.High && sheetsNow() > 5)
        when {
            !checked && big && route != Route.CanonApp -> confirmBig = uri0
            live.status?.online == false && Later.supports(route) -> askLater = uri0
            else -> go(uri0)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { file = uri; verso = null; msg = ""; editable = false }
    }
    fun pick() = picker.launch(arrayOf("application/pdf", "image/*"))

    // Préréglage venu d'un raccourci : appliqué, puis choix du document si aucun.
    val pending = PendingPrint.preset
    LaunchedEffect(pending) {
        if (pending == null) return@LaunchedEffect
        PendingPrint.preset = null
        mode = 0
        applyPreset(pending)
        if (file == null) pick()
    }

    // « Copier avec la Canon » : A4, 1 page par feuille, envoi dès le document chargé.
    LaunchedEffect(PendingPrint.copy, info) {
        val f = file
        if (!PendingPrint.copy || f == null || info == null) return@LaunchedEffect
        PendingPrint.copy = false
        mode = 0; copies = 1; range = ""; duplex = false
        extras = Extras()
        setOpts(opts.copy(paper = Paper.A4, nUp = 1, fill = false, borderless = false))
        request(f)
    }

    // Planche photos : format de case en cm (largeur × hauteur, portrait).
    val sheetSizes = listOf("Identité 3,5×4,5" to (3.5f to 4.5f), "5×5" to (5f to 5f), "6×9" to (6f to 9f), "9×13" to (8.9f to 12.7f), "10×15" to (10.2f to 15.2f))
    var sheet by keep("Print.sheet") { mutableIntStateOf(0) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; msg = "Préparation de la planche…"
            msg = try {
                val (w, h) = sheetSizes[sheet].second
                val bmp = withContext(Dispatchers.IO) {
                    val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("fichier illisible")
                    val b = Images.decode(raw, 3000) ?: throw IOException("image illisible")
                    Images.photoSheet(b, w, h)
                }
                if (route == Route.Driver) driverSheet(ctx, ip, drv, bmp, opts.color, copies, 300, colorFix = true) { msg = it }
                else { printBitmap(ctx, "planche", bmp); "Planche prête. Au premier essai, mesurez une photo à la règle." }
            } catch (e: Exception) { "Échec : ${e.message}" }
            busy = false
        }
    }

    val pages = info?.pages ?: 0
    val multi = route == Route.Driver || route == Route.Ipp
    val paperLabel = if (route == Route.Driver) drv.text("PageSize") ?: "A4" else opts.paper.label
    val sheetMode = mode == 1
    ActionScreen(m, bottom = {
        StatusMsg(msg, busy)
        ErrorActions(
            msg, busy,
            onRetry = file?.let { f -> { go(f) } },
            onOther = { UiPrefs.expert = true; jump("route") },
            onLater = file?.takeIf { Later.supports(route) }?.let { f -> { later(f) } },
        )
        verso?.let { v ->
            BigButton("Imprimer le verso", Icons.Filled.FlipToBack, Brand.Copy, busy = busy) {
                scope.launch {
                    busy = true
                    msg = try { output(Uri.fromFile(v), "application/pdf", oneCopy = true, o = versoOpts ?: opts, rg0 = "") } catch (e: Exception) { "Échec : ${e.message}" }
                    verso = null; busy = false
                }
            }
        }
        val f = file
        if (!sheetMode && f != null && !busy && route != Route.CanonApp) Hint(
            Estimate.text(
                Estimate.pages(if (route == Route.Driver) range else "", pages), if (multi) copies else 1,
                if (extras.mode == Imposition.Normal) opts.nUp else 1, extras.mode, extras.poster, duplex, opts.quality, opts.color,
            ),
        )
        if (sheetMode) BigButton("Choisir la photo et imprimer", Icons.Filled.PhotoLibrary, Brand.Print, busy = busy) {
            photoPicker.launch(arrayOf("image/*"))
        } else BigButton(
            when {
                f == null -> "Choisir un document"
                route == Route.CanonApp -> "Ouvrir dans Canon PRINT"
                multi && copies > 1 -> "Imprimer · $copies exemplaires"
                else -> "Imprimer"
            },
            if (f == null) Icons.Filled.UploadFile else Icons.Filled.Print, Brand.Print, busy = busy,
        ) { if (f == null) pick() else request(f) }
    }) {
        Hero("Imprimer", "${route.label} · $paperLabel · " + (if (opts.color) "Couleur" else "N&B"), Icons.Filled.Print, Brand.Print)

        // Mode : document ou planche photos.
        Segmented(listOf(0, 1), mode, { if (it == 0) "Document" else "Planche photos" },
            { if (it == 0) Icons.Filled.Description else Icons.Filled.PhotoLibrary }) { mode = it }

        // Préréglages : enregistrés, récents, « Enregistrer ».
        PresetBar(
            saved, recent, { current() }, ::applyPreset,
            onSave = { n ->
                val l = PrintPresets.saved(prefs).filter { it.name != n } + current(n)
                PrintPresets.setSaved(prefs, l); saved = l; Shortcuts.update(ctx)
            },
            onDelete = { p ->
                val before = saved
                saved = saved - p
                undoable(appScope, snack, "Préréglage « ${p.name} » supprimé", onUndo = { saved = before }) {
                    PrintPresets.setSaved(prefs, PrintPresets.saved(prefs).filter { it.name != p.name }); Shortcuts.update(ctx)
                }
            },
        )

        if (!sheetMode) {
            DocCard(info, file != null, ::pick, onZoom = if (file != null) ({ zoom = true }) else null) {
                file = null; verso = null; msg = ""; editable = false
            }
            if (editable && onEdit != null && file != null) OutlinedButton(onClick = onEdit, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Edit, null); Spacer(Modifier.width(6.dp)); Text(editLabel)
            }
            // Résumé : une puce par réglage, ouvre la section correspondante.
            SummaryChips(
                listOfNotNull(
                    route.label to "route",
                    (if (route == Route.Driver) drv.text("MediaType") else opts.type.label)?.let { it.take(22) to "paper" },
                    opts.orient.label to "layout",
                    (if (extras.mode != Imposition.Normal) extras.mode.label else if (opts.nUp > 1) "${opts.nUp} pages/feuille" else null)?.let { it to "layout" },
                    opts.quality.label + (if (extras.eco) " · éco" else "") to "quality",
                    if (range.isNotBlank()) "Pages $range" to "pages" else null,
                    if (duplex) "Recto-verso" to "duplex" else null,
                    if (extras.active() && extras.mode == Imposition.Normal && !extras.eco) "Ajouts" to "extras" else null,
                ),
            ) { jump(it) }
        } else {
            Section("Planche photos", Icons.Filled.PhotoLibrary, sub = "Une photo répétée sur une feuille A4", accent = Brand.Docs[0]) {
                Chips(sheetSizes.indices.toList(), sheet, { sheetSizes[it].first }) { sheet = it }
                Hint("Photo recadrée au centre, traits de coupe gris. Papier photo A4 conseillé.")
            }
        }

        // ----- Essentiel : toujours visible -----
        Section("Essentiel", Icons.Filled.Tune) {
            if (!sheetMode && route != Route.Ipp) {
                if (route == Route.Driver) {
                    if (drv.err.isNotEmpty()) Text(drv.err, color = MaterialTheme.colorScheme.error)
                    DriverPicker(drv, "PageSize", "Format", Icons.Filled.CropFree)
                } else Picker("Format", Icons.Filled.CropFree, Paper.entries.map { it.name to it.label }, opts.paper.name) { setOpts(opts.copy(paper = Paper.valueOf(it))) }
            }
            Segmented(listOf(true, false), opts.color, { if (it) "Couleur" else "Noir et blanc" },
                { if (it) Icons.Filled.Palette else Icons.Filled.FilterBAndW }) { setOpts(opts.copy(color = it)) }
            if (multi) Counter("Exemplaires", copies, 1..99, Icons.Filled.Collections) { copies = it }
        }

        if (UiPrefs.expert) CFold("route", "Envoyer avec", Icons.Filled.Tune, open, jumps, sub = route.label, help = "route", onToggle = ::toggle) {
            ChoiceGrid(
                Route.entries, route, 2, { it.label }, { it.sub }, ::routeIcon,
                enabled = { it != Route.Driver || Gutenprint.available },
            ) { setRoute(it) }
            when (route) {
                Route.Driver -> if (!Gutenprint.available) Hint("Pilote absent de cette version (étape CI « Gutenprint »).")
                    else Hint("Sans service Canon : papier, qualité, copies et pages envoyés à l'imprimante (BJNP). G3000 expérimentale.")
                Route.Android -> Hint("Fenêtre Android : format, orientation et couleur transmis ; type de papier et qualité à confirmer dans « Plus d'options ».")
                Route.CanonApp -> Hint("Le document préparé (format, brouillon, pages par feuille, plage) s'ouvre dans l'appli Canon.")
                Route.Ipp -> Hint("Envoi direct sans fenêtre, si l'imprimante accepte IPP. Sinon, repli sur la fenêtre Android.")
            }
        }

        if (route != Route.Ipp) CFold(
            "paper", "Papier", Icons.Filled.Layers, open, jumps,
            sub = if (route == Route.Driver) drv.text("MediaType") else opts.type.label, help = "paper", onToggle = ::toggle,
        ) {
            if (route == Route.Driver) {
                DriverPicker(drv, "MediaType", "Type de papier", Icons.Filled.Style)
                DriverPicker(drv, "InputSlot", "Alimentation", Icons.AutoMirrored.Filled.Input)
                DriverPicker(drv, "Resolution", "Résolution de l'imprimante", Icons.Filled.HighQuality)
            } else {
                Picker("Type de papier", Icons.Filled.Style, MediaType.entries.map { it.name to it.label }, opts.type.name) { setOpts(opts.copy(type = MediaType.valueOf(it))) }
                Hint(opts.reminder())
            }
        }

        if (!sheetMode && route != Route.Ipp) CFold(
            "layout", "Mise en page", Icons.AutoMirrored.Filled.ViewQuilt, open, jumps,
            sub = listOfNotNull(
                opts.orient.label, if (extras.mode != Imposition.Normal) extras.mode.label else "${opts.nUp}/feuille",
                if (opts.borderless) "sans bordure" else null,
            ).joinToString(" · "),
            help = "layout", onToggle = ::toggle,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val land = when (opts.orient) { Orient.Landscape -> true; Orient.Portrait -> false; Orient.Auto -> info?.wide == true }
                SheetGlyph(land, opts.nUp, opts.color, Modifier.size(88.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label("Orientation")
                    Segmented(Orient.entries, opts.orient, { it.label }, ::orientIcon) { setOpts(opts.copy(orient = it)) }
                }
            }
            Label("Type de mise en page")
            Chips(Imposition.entries, extras.mode, { it.label }) {
                extras = extras.copy(mode = it)
                if (it == Imposition.Booklet) duplex = true
            }
            Hint(extras.mode.sub)
            when (extras.mode) {
                Imposition.Normal -> {
                    Label("Pages par feuille")
                    Chips(listOf(1, 2, 4, 6, 9), opts.nUp, { "$it" }) { setOpts(opts.copy(nUp = it)) }
                }
                Imposition.Poster -> {
                    Label("Taille de l'affiche")
                    Chips(listOf(2, 3, 4), extras.poster, { "$it×$it feuilles" }) { extras = extras.copy(poster = it) }
                }
                else -> {}
            }
            OutlinedButton(enabled = file != null, modifier = Modifier.fillMaxWidth(), onClick = { cropOpen = true }) {
                Text(
                    if (extras.crop != null || outF.fmt != Fmt.Original) "Zone et taille : modifiées" else "Choisir une zone et la taille de sortie",
                )
            }
            if (extras.crop != null || outF.fmt != Fmt.Original) {
                Hint("Zone appliquée à toutes les pages. Taille de sortie : 1 page par feuille, mise en page normale.")
                TextButton(onClick = { extras = extras.copy(crop = null); outF = OutFmt() }) { Text("Réinitialiser zone et taille") }
            }
            Switcher("Sans bordure", opts.borderless, "Photo jusqu'au bord", Icons.Filled.CropFree) { setOpts(opts.copy(borderless = it)) }
            Switcher("Remplir la page", opts.fill, "Photo recadrée pour couvrir la case", Icons.Filled.Crop) { setOpts(opts.copy(fill = it)) }
            Switcher("Taille réelle (100 %)", opts.actual, "PDF A4 sans réduction : papeterie, plans, gabarits", Icons.Filled.Straighten) { setOpts(opts.copy(actual = it)) }
            if (route == Route.Driver) {
                TrayRow()
                Label("Repère perforatrice")
                Chips(Punch.entries, opts.punch, { it.label }) { setOpts(opts.copy(punch = it)) }
                if (opts.punch != Punch.None) Switcher("Recto-verso", opts.punchBack, "Repère à droite sur les pages paires") { setOpts(opts.copy(punchBack = it)) }
            }
        }

        if (UiPrefs.expert && !sheetMode && route != Route.Ipp) CFold(
            "extras", "Ajouts sur les pages", Icons.Filled.Edit, open, jumps,
            sub = listOfNotNull(
                extras.watermark.takeIf { it.isNotBlank() }?.let { "Filigrane" }, if (extras.numbers) "Numéros" else null,
                if (extras.header.isNotBlank() || extras.date) "En-tête" else null, if (extras.mirror) "Miroir" else null,
                if (extras.footer.isNotBlank()) "Pied de page" else null,
            ).joinToString(" · ").ifEmpty { "Filigrane, numéros, en-tête, miroir" },
            onToggle = ::toggle,
        ) {
            OutlinedTextField(
                extras.watermark, { extras = extras.copy(watermark = it) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Filigrane (vide = aucun)") }, placeholder = { Text("ex. COPIE, CONFIDENTIEL") },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("COPIE", "CONFIDENTIEL", "BROUILLON").forEach { w ->
                    FilterChip(selected = extras.watermark == w, onClick = { extras = extras.copy(watermark = if (extras.watermark == w) "" else w) }, label = { Text(w) })
                }
            }
            OutlinedTextField(
                extras.header, { extras = extras.copy(header = it) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("En-tête (vide = aucun)") },
            )
            Switcher("Date en haut à droite", extras.date) { extras = extras.copy(date = it) }
            Switcher("Numéros de feuille", extras.numbers, "En bas : 1 / 4") { extras = extras.copy(numbers = it) }
            if (extras.numbers) {
                Counter("Premier numéro", extras.numStart, 1..999) { extras = extras.copy(numStart = it) }
                Chips(listOf(1, 2), extras.numStep, { "+$it" }) { extras = extras.copy(numStep = it) }
            }
            OutlinedTextField(
                extras.footer, { extras = extras.copy(footer = it) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Pied de page (vide = aucun)") },
            )
            Switcher("Impression miroir", extras.mirror, "Transfert sur T-shirt : image inversée") { extras = extras.copy(mirror = it) }
        }

        if (cropOpen) file?.let { f ->
            CropDialog(
                extras.crop, info?.let { inf -> if (inf.mime == "application/pdf") pdfCm(ctx, f) else null }, outF, { outF = it },
                load = { firstPage(ctx, f) },
                onDone = { c -> extras = extras.copy(crop = c); cropOpen = false },
                onCancel = { cropOpen = false },
            )
        }
        if (zoom) file?.let { f -> ZoomPreview(f) { zoom = false } }
        confirmBig?.let { u ->
            AlertDialog(
                onDismissRequest = { confirmBig = null },
                title = { Text("Gros travail") },
                text = { Text("${sheetsNow()} feuilles" + (if (opts.quality == Quality.High) " en qualité élevée" else "") + ". Papier et encre suffisants ?") },
                confirmButton = { TextButton(onClick = { confirmBig = null; request(u, checked = true) }) { Text("Imprimer") } },
                dismissButton = { TextButton(onClick = { confirmBig = null }) { Text("Annuler") } },
            )
        }
        askLater?.let { u ->
            AlertDialog(
                onDismissRequest = { askLater = null },
                title = { Text("Imprimante injoignable") },
                text = { Text("Mettre en attente ? L'impression partira seule dès que l'imprimante répond.") },
                confirmButton = { TextButton(onClick = { askLater = null; later(u) }) { Text("Imprimer plus tard") } },
                dismissButton = {
                    Row {
                        TextButton(onClick = { askLater = null; go(u) }) { Text("Essayer quand même") }
                        TextButton(onClick = { askLater = null }) { Text("Annuler") }
                    }
                },
            )
        }

        if (route != Route.Ipp) CFold(
            "quality", "Qualité", Icons.Filled.HighQuality, open, jumps,
            sub = opts.quality.label + (if (extras.eco) " · économie d'encre" else ""), help = "quality", onToggle = ::toggle,
        ) {
            Segmented(Quality.entries, opts.quality, { it.label }, ::qualityIcon) { setOpts(opts.copy(quality = it)) }
            if (opts.quality == Quality.Draft) Hint("Brouillon : couleurs éclaircies, environ 40 % d'encre en moins.")
            Switcher("Économie d'encre", extras.eco, "Texte noir imprimé en gris foncé, couleurs éclaircies (~25 % d'encre).") {
                extras = extras.copy(eco = it)
            }
        }

        if (UiPrefs.expert && !sheetMode && route == Route.Driver) CFold(
            "pages", "Pages", Icons.Filled.FormatListNumbered, open, jumps,
            sub = (if (range.isBlank()) "Toutes" else "Pages $range") + (if (pages > 0) " · document : $pages p." else ""),
            onToggle = ::toggle,
        ) {
            if (copies > 1) Switcher("Assembler", collate, if (collate) "1-2-3, 1-2-3" else "1-1, 2-2, 3-3", Icons.Filled.Layers) { collate = it }
            OutlinedTextField(
                range, { range = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Pages (vide = toutes)") }, placeholder = { Text("ex. 1-3, 5") },
                leadingIcon = { Icon(Icons.Filled.FormatListNumbered, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )
            Switcher("Ordre inverse", reverse, "Dernière page d'abord", Icons.Filled.SwapVert) { reverse = it }
        }

        if (!sheetMode && route != Route.CanonApp) CFold(
            "duplex", "Recto-verso manuel", Icons.Filled.FlipToBack, open, jumps,
            sub = if (duplex) "Activé · impaires puis paires" else "PDF : impaires puis paires", help = "duplex", onToggle = ::toggle,
        ) {
            Switcher("Activer", duplex) { duplex = it }
            if (duplex) {
                Switcher("Verso en ordre inverse", versoRev) { versoRev = it }
                Hint("Recto-verso : une copie, toutes les pages. Faites un essai sur 2 feuilles pour trouver le bon sens.")
            }
        }

        if (UiPrefs.expert) CFold("more", "Autres options", Icons.Filled.MoreHoriz, open, jumps, onToggle = ::toggle) {
            OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_PRINT_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Service d'impression Android")
            }
            Hint("Astuce : depuis Galerie ou Fichiers, « Partager » puis « Imprimer avec la Canon ».")
        }
    }
}

/** Taille (cm) de la 1re page d'un PDF. */
fun pdfCm(ctx: Context, uri: Uri): Pair<Float, Float>? = runCatching {
    ctx.contentResolver.openFileDescriptor(uri, "r")!!.use { fd ->
        android.graphics.pdf.PdfRenderer(fd).use { r -> r.openPage(0).use { p -> p.width * 2.54f / 72f to p.height * 2.54f / 72f } }
    }
}.getOrNull()

/** Première page (PDF rendu ou image décodée), pour choisir une zone. */
fun firstPage(ctx: Context, uri: Uri): Bitmap? = runCatching {
    val mime = ctx.contentResolver.getType(uri) ?: ""
    if (mime == "application/pdf") {
        ctx.contentResolver.openFileDescriptor(uri, "r")!!.use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { r ->
                r.openPage(0).use { p ->
                    val k = 1400f / maxOf(p.width, p.height)
                    val b = Bitmap.createBitmap((p.width * k).toInt(), (p.height * k).toInt(), Bitmap.Config.ARGB_8888)
                    b.eraseColor(android.graphics.Color.WHITE)
                    p.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    b
                }
            }
        }
    } else {
        val raw = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        Images.decode(raw, 1400)
    }
}.getOrNull()
