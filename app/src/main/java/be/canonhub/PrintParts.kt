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
