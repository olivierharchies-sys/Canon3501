@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package be.canonhub

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material.icons.filled.FlipToFront
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.Input
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** État de l'atelier (conservé quand on change d'écran). */
object StudioStore {
    var doc by mutableStateOf<SDoc?>(null)
    var side by mutableIntStateOf(0)
    var sel by mutableStateOf<Long?>(null)
    var product by mutableStateOf(SProduct.Postcard)
    var format by mutableStateOf(SFormat.PostA6)
    var occasion by mutableStateOf(Occasion.Holiday)
    var fill by mutableStateOf(true)
    var marks by mutableStateOf(true)
    var crop by mutableStateOf(false)
    var tab by mutableIntStateOf(0)
    var sheets by mutableIntStateOf(1)
    var hist by mutableIntStateOf(0)
    private val past = ArrayDeque<SDoc>()
    private val future = ArrayDeque<SDoc>()
    private var pre: SDoc? = null

    val canUndo get() = hist >= 0 && past.isNotEmpty()
    val canRedo get() = hist >= 0 && future.isNotEmpty()

    private fun push(d: SDoc) { past.addLast(d); if (past.size > 60) past.removeFirst() }

    /** Modification enregistrée dans l'historique. */
    fun set(d: SDoc) { end(); doc?.let { if (it != d) push(it) }; future.clear(); doc = d; hist++ }

    /** Geste ou curseur en cours : un seul pas d'historique jusqu'à [end]. */
    fun begin() { if (pre == null) pre = doc }
    fun live(d: SDoc) { begin(); doc = d }
    fun end() {
        val p = pre ?: return
        pre = null
        if (p != doc) { push(p); future.clear(); hist++ }
    }

    fun undo() { end(); val p = past.removeLastOrNull() ?: return; doc?.let { future.addLast(it) }; doc = p; fixSel(); hist++ }
    fun redo() { end(); val n = future.removeLastOrNull() ?: return; doc?.let { past.addLast(it) }; doc = n; fixSel(); hist++ }
    private fun fixSel() { if (layer == null) sel = null; side = side.coerceIn(0, (doc?.sides?.size ?: 1) - 1) }

    fun open(d: SDoc) { pre = null; past.clear(); future.clear(); doc = d; side = 0; sel = null; crop = false; tab = 0; hist++ }
    fun close() { end(); doc = null; sel = null }

    val layer: SLayer? get() = doc?.side(side)?.layers?.firstOrNull { it.id == sel }
    fun edit(f: (SLayer) -> SLayer) { val d = doc ?: return; val id = sel ?: return; set(d.withLayer(side, id, f)) }
    fun editLive(f: (SLayer) -> SLayer) { val d = doc ?: return; val id = sel ?: return; live(d.withLayer(side, id, f)) }
    fun editSide(f: (SSide) -> SSide) { val d = doc ?: return; set(d.withSide(side, f)) }

    fun add(l: SLayer) { editSide { it.copy(layers = it.layers + l) }; sel = l.id }
    fun delete() { val id = sel ?: return; editSide { s -> s.copy(layers = s.layers.filter { it.id != id }) }; sel = null }
    fun duplicate() {
        val l = layer ?: return
        add(l.copy(id = SIds.next(), cx = l.cx + 3f, cy = l.cy + 3f, locked = false))
    }

    /** Déplace le calque dans la pile : +1 vers l'avant, -1 vers l'arrière, ±99 tout devant/derrière. */
    fun order(dir: Int) {
        val id = sel ?: return
        editSide { s ->
            val l = s.layers.toMutableList(); val i = l.indexOfFirst { it.id == id }
            if (i < 0) return@editSide s
            val x = l.removeAt(i)
            l.add((i + dir).coerceIn(0, l.size), x)
            s.copy(layers = l)
        }
    }
}

internal val StudioBrand = Brand.Studio

private fun productIcon(p: SProduct): ImageVector = when (p) {
    SProduct.Postcard -> Icons.Filled.Mail
    SProduct.Greeting -> Icons.Filled.Style
    SProduct.Poster -> Icons.Filled.Wallpaper
    SProduct.Invite -> Icons.Filled.AutoAwesome
    SProduct.Collage -> Icons.AutoMirrored.Filled.ViewQuilt
    SProduct.Business -> Icons.Filled.CreditCard
}

internal fun paperHint(f: SFormat): String = when {
    f == SFormat.Labels -> "Planche d'étiquettes A4 × 21 (63,5×38,1, type L7160). Faites un essai sur papier ordinaire, superposé à la planche à la lumière."
    f.product == SProduct.Poster -> "Papier photo ou ordinaire. Mosaïque : coupez la marge d'une feuille et collez-la sur le recouvrement de la suivante."
    f == SFormat.IdPhoto || f == SFormat.Booth || f.product == SProduct.Collage && !f.duplex -> "Papier photo brillant, bac arrière."
    else -> "Papier carte ou photo mat 200 à 275 g, bac arrière. Choisissez le type de papier correspondant ci-dessous."
}

/** Atelier Créations : galerie de modèles puis éditeur à calques. */
@Composable
fun StudioScreen(m: Modifier, prefs: PrinterPrefs, ip: String, onPrint: (Uri) -> Unit) {
    val s = StudioStore
    val d = s.doc
    if (d == null) StudioGallery(m) else {
        BackHandler { s.close() }
        StudioEditor(m, d, prefs, ip, onPrint)
    }
}

// ===================== Galerie =====================

@Composable
private fun StudioGallery(m: Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = StudioStore
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(StudioProjects.list(ctx)) }
    val snack = LocalSnack.current
    val appScope = LocalAppScope.current
    val f = s.format
    val tpls = remember(f) { StudioTpl.list(f) }
    val occ = s.occasion
    val thumbs by produceState<List<Bitmap?>>(emptyList(), f, occ) {
        value = withContext(Dispatchers.Default) {
            tpls.map { t -> runCatching { StudioDraw.preview(ctx, t.make(f, occ), 0, 260, edit = true) }.getOrNull() }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        uris.forEach { CalProjects.persist(ctx, it) }
        scope.launch {
            busy = true; msg = "Analyse de ${uris.size} photo(s)…"
            msg = try {
                val ph = withContext(Dispatchers.IO) { uris.mapNotNull { CalEngine.analyze(ctx, it) } }
                s.open(StudioTpl.auto(f, occ, ph).copy(name = "${f.label} ${occ.label}".trim()))
                "Composé automatiquement : retouchez à volonté."
            } catch (e: Throwable) { "Échec : ${e.message ?: e.javaClass.simpleName}" }
            busy = false
        }
    }


    ActionScreen(m, bottom = {
        StatusMsg(msg, busy)
        BigButton("Assistant : choisir des photos", Icons.Filled.AutoAwesome, StudioBrand, busy = busy) {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }) {
        Hero("Créations", "Cartes, affiches, faire-part, collages, cartes de visite", Icons.Filled.Palette, StudioBrand)
        Label("1. Produit")
        ChoiceGrid(SProduct.entries, s.product, 2, { it.label }, { it.sub }, { productIcon(it) }) { p ->
            s.product = p; s.format = SFormat.entries.first { it.product == p }
            s.occasion = when (p) { SProduct.Greeting -> Occasion.Wishes; SProduct.Invite -> Occasion.Wedding; SProduct.Postcard -> Occasion.Holiday; else -> Occasion.Free }
        }
        Label("2. Format")
        Chips(SFormat.entries.filter { it.product == s.product }, f, { it.label }) { s.format = it }
        Hint(f.sub + (StudioPrint.scaleOf(f).let { k -> if (k < 0.995f) " · imprimé à ${(k * 100).roundToInt()} %" else "" }) +
            (if (f.duplex || f.fold > 0) " · recto-verso guidé" else ""))
        if (f.product != SProduct.Business && f != SFormat.IdPhoto && f != SFormat.Labels) {
            Label("3. Occasion")
            Chips(Occasion.entries, occ, { it.label }) { s.occasion = it }
        }
        Label("Modèles (touchez pour ouvrir)")
        tpls.chunked(3).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { c, t ->
                    val i = r * 3 + c
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable {
                        s.open(t.make(f, occ).copy(name = "${f.label} ${t.name}"))
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center) {
                            thumbs.getOrNull(i)?.let { Image(it.asImageBitmap(), t.name, Modifier.padding(6.dp)) }
                        }
                        Text(t.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { s.open(StudioTpl.blank(f).themed(0).copy(name = f.label)) }) { Text("Page blanche") }
        if (saved.isNotEmpty()) {
            Section("Mes créations", Icons.Filled.FolderOpen) {
                saved.forEach { sv ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable {
                            runCatching { StudioProjects.load(sv) }.onSuccess { s.open(it); s.format = it.format; s.product = it.format.product }
                                .onFailure { msg = "Projet illisible : ${it.message}" }
                        }) {
                            Text(sv.name, fontWeight = FontWeight.SemiBold)
                            Text("${sv.format.label} · ${java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.FRANCE).format(java.util.Date(sv.date))}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = {
                            saved = saved.filter { it != sv }
                            undoable(appScope, snack, "« ${sv.name} » supprimé", onUndo = { saved = StudioProjects.list(ctx) }) {
                                StudioProjects.delete(sv)
                            }
                        }) { Icon(Icons.Filled.Delete, "Supprimer") }
                    }
                }
            }
        }
    }
}
