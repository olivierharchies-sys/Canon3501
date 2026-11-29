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

private val StudioBrand = Brand.Studio

private fun productIcon(p: SProduct): ImageVector = when (p) {
    SProduct.Postcard -> Icons.Filled.Mail
    SProduct.Greeting -> Icons.Filled.Style
    SProduct.Poster -> Icons.Filled.Wallpaper
    SProduct.Invite -> Icons.Filled.AutoAwesome
    SProduct.Collage -> Icons.AutoMirrored.Filled.ViewQuilt
    SProduct.Business -> Icons.Filled.CreditCard
}

private fun paperHint(f: SFormat): String = when {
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
    var confirmDel by remember { mutableStateOf<StudioSaved?>(null) }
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

    confirmDel?.let { sv ->
        AlertDialog(
            onDismissRequest = { confirmDel = null },
            title = { Text("Supprimer « ${sv.name} » ?") },
            confirmButton = { TextButton(onClick = { StudioProjects.delete(sv); saved = StudioProjects.list(ctx); confirmDel = null }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { confirmDel = null }) { Text("Annuler") } },
        )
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
                        IconButton(onClick = { confirmDel = sv }) { Icon(Icons.Filled.Delete, "Supprimer") }
                    }
                }
            }
        }
    }
}

// ===================== Éditeur =====================

private enum class Pick { Add, Replace, Bg }

private fun aspectOf(ctx: Context, u: Uri): Float = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
    val r = CalImg.rotation(ctx, u)
    val (w, h) = if (r == 90 || r == 270) o.outHeight to o.outWidth else o.outWidth to o.outHeight
    if (w > 0 && h > 0) w.toFloat() / h else 1.5f
}.getOrDefault(1.5f)

private class Raw(var id: Long = 0, var cx: Float = 0f, var cy: Float = 0f, var rot: Float = 0f, var grab: Long = 0)

@Composable
private fun StudioEditor(m: Modifier, d: SDoc, prefs: PrinterPrefs, ip: String, onPrint: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = StudioStore
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val bitmaps = remember { mutableStateMapOf<String, Bitmap>() }
    val need = remember(d) {
        buildSet {
            d.sides.forEach { sd -> sd.layers.forEach { l -> l.uri?.let { add(it) } }; sd.bgUri?.let { add(if (sd.bgBlur) "$it#b" else it) } }
        }
    }
    LaunchedEffect(need) {
        need.filter { it !in bitmaps }.forEach { key ->
            val blur = key.endsWith("#b"); val u = key.removeSuffix("#b")
            val b = withContext(Dispatchers.IO) { CalImg.load(ctx, Uri.parse(u), if (blur) 400 else 1400)?.let { if (blur) CalImg.blur(it) else it } }
            if (b != null) bitmaps[key] = b
        }
    }
    val img = remember { StudioDraw.Img { u, blur -> bitmaps[if (blur) "$u#b" else u] } }

    var pickFor by remember { mutableStateOf(Pick.Add) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        uris.forEach { CalProjects.persist(ctx, it) }
        val dd = s.doc ?: return@rememberLauncherForActivityResult
        when (pickFor) {
            Pick.Replace -> s.edit { it.copy(uri = uris.first().toString(), fx = 0.5f, fy = 0.5f, zoom = 1f) }
            Pick.Bg -> s.editSide { it.copy(bgUri = uris.first().toString()) }
            Pick.Add -> scope.launch {
                var cur = dd
                val rest = ArrayList<Uri>()
                // Cases vides de la face d'abord, puis nouveaux calques.
                uris.forEach { u ->
                    val slot = cur.side(s.side).layers.firstOrNull { it.isSlot }
                    if (slot != null) { cur = cur.withLayer(s.side, slot.id) { it.copy(uri = u.toString()) } } else { rest += u }
                }
                val asp = withContext(Dispatchers.IO) { rest.map { aspectOf(ctx, it) } }
                var last: Long? = null
                rest.forEachIndexed { i, u ->
                    val a = asp[i]
                    val k = 0.6f * min(cur.w, cur.h)
                    val (w, h) = if (a >= 1f) k to k / a else k * a to k
                    val l = SLayer(LKind.Photo, cur.w / 2 + i * 4f, cur.h / 2 + i * 4f, w, h, uri = u.toString(), shadow = true)
                    cur = cur.withSide(s.side) { it.copy(layers = it.layers + l) }; last = l.id
                }
                s.set(cur); last?.let { s.sel = it }
            }
        }
    }
    fun pick(p: Pick) { pickFor = p; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    val drv = rememberDriver(prefs, true)
    val sp = remember { ctx.getSharedPreferences("studio", Context.MODE_PRIVATE) }
    var dx by remember { mutableStateOf(sp.getFloat("dx", 0f)) }
    var dy by remember { mutableStateOf(sp.getFloat("dy", 0f)) }
    var verso by remember { mutableStateOf(0) }   // 1 : verso du document, 2 : verso du test
    val direct = Gutenprint.available && ip.isNotBlank()
    val f = d.format
    val two = d.sides.size > 1 && (f.duplex || f.fold > 0)

    suspend fun send(file: File, copies: Int): String {
        val base = drv.selFor(true)
        val sel = if (drv.choices["PageSize"]?.any { it.name == "A4" } == true) base + ("PageSize" to "A4") else base
        val r = Gutenprint.print(ctx, ip, Uri.fromFile(file), "application/pdf", sel, borderless = false, fill = false, dpi = 300,
            truePage = true, job = Gutenprint.Job(copies = copies, orient = Orient.Portrait), colorFix = true) { t -> msg = t }
        markPrint(ctx)
        return r
    }

    fun pdf(sides: List<Int>): File = StudioPrint.pdf(ctx, s.doc ?: d, sides, s.fill || f.cells == 1, s.marks, dx, dy) { t -> scope.launch { msg = t } }

    fun run(label: String, block: suspend () -> String) {
        scope.launch {
            busy = true; msg = label
            msg = try { block() } catch (e: OutOfMemoryError) { "Mémoire insuffisante." } catch (e: Throwable) { "Échec : ${e.message ?: e.javaClass.simpleName}" }
            busy = false
        }
    }

    fun print() = run("Préparation…") {
        if (!direct) {
            val file = withContext(Dispatchers.Default) { pdf(d.sides.indices.toList()) }
            withContext(Dispatchers.Main) { onPrint(Uri.fromFile(file)) }
            if (two) "PDF prêt. Recto-verso manuel : imprimez la page 1, retournez la feuille comme une page de livre, puis la page 2."
            else "PDF prêt : choisissez le papier puis imprimez en taille réelle (100 %)."
        } else {
            val file = withContext(Dispatchers.Default) { pdf(listOf(0)) }
            val r = send(file, s.sheets)
            if (two) { verso = 1; "Recto envoyé. Suivez les consignes pour le verso." } else r
        }
    }

    if (verso != 0) {
        AlertDialog(
            onDismissRequest = { verso = 0 },
            title = { Text("Impression du verso") },
            text = {
                Text("1. Attendez la fin de l'impression et le séchage (1 à 2 min sur papier photo).\n" +
                    "2. Prenez la ou les feuilles, face imprimée vers vous.\n" +
                    "3. Retournez-les comme une page de livre : le bord gauche passe à droite, le haut reste en haut.\n" +
                    "4. Remettez-les dans le bac arrière, face imprimée vers l'arrière : le même bord entre en premier.\n" +
                    "5. Touchez « Imprimer le verso ».")
            },
            confirmButton = {
                TextButton(onClick = {
                    val k = verso; verso = 0
                    run("Verso…") {
                        if (k == 2) send(withContext(Dispatchers.Default) { StudioPrint.duplexTest(ctx, true, dx, dy) }, 1) +
                            "\nRegardez à la lumière : décalez le verso avec les curseurs si les croix rouges ne couvrent pas les noires (1 trait = 2 mm)."
                        else send(withContext(Dispatchers.Default) { pdf((1 until d.sides.size).toList()) }, s.sheets)
                    }
                }) { Text("Imprimer le verso") }
            },
            dismissButton = { TextButton(onClick = { verso = 0 }) { Text("Plus tard") } },
        )
    }

    var showLayers by remember { mutableStateOf(false) }
    var showPrint by remember { mutableStateOf(false) }
    var textEdit by remember { mutableStateOf<Long?>(null) }
    var stickerFor by remember { mutableStateOf<Long?>(null) }   // NEW_STICKER : nouveau
    var panelOpen by remember { mutableStateOf(true) }
    var pageOpen by remember { mutableStateOf(false) }
    val panelH = (LocalConfiguration.current.screenHeightDp * 0.30f).coerceIn(150f, 320f).dp

    fun addText() {
        val dd = s.doc ?: d
        val k = min(dd.w, dd.h); val sz = k * 0.07f
        val l = SLayer(LKind.Text, dd.w / 2, dd.h / 2, dd.w * 0.7f, sz * 1.35f + 1f, text = "Votre texte", size = sz,
            color = CAL_PALS[dd.pal].ink.toLong() and 0xFFFFFFFFL, role = Role.INK)
        s.add(l); s.crop = false; textEdit = l.id
    }
    fun addShape(sh: LShape) {
        val dd = s.doc ?: d
        val k = min(dd.w, dd.h) * 0.25f
        val h = if (sh == LShape.Line) 1f else k
        s.add(SLayer(LKind.Shape, dd.w / 2, dd.h / 2, k, h, shape = sh, fill = CAL_PALS[dd.pal].accent.toLong() and 0xFFFFFFFFL, role = Role.ACCENT))
        s.crop = false
    }
    fun addSticker(e: String) {
        val dd = s.doc ?: d
        val k = min(dd.w, dd.h) * 0.18f
        s.add(SLayer(LKind.Sticker, dd.w / 2, dd.h / 2, k, k, text = e)); s.crop = false
    }
    fun addQr() {
        val dd = s.doc ?: d
        val k = min(dd.w, dd.h) * 0.3f
        s.add(SLayer(LKind.Qr, dd.w / 2, dd.h / 2, k, k, text = "https://", color = 0xFF000000)); s.crop = false
    }

    // Édition du texte : fenêtre dédiée, clavier ouvert, texte sélectionné.
    textEdit?.let { id ->
        val l0 = s.doc?.side(s.side)?.layers?.firstOrNull { it.id == id }
        if (l0 == null) textEdit = null else TextDialog(l0.text) { t ->
            if (t != null) {
                s.sel = id
                s.edit { it.copy(text = t, h = it.size * 1.35f * (t.count { c -> c == '\n' } + 1) + 1f) }
            }
            textEdit = null
        }
        Unit
    }
    stickerFor?.let { id ->
        StickerDialog(onDismiss = { stickerFor = null }) { e ->
            if (id == NEW_STICKER) addSticker(e) else { s.sel = id; s.edit { it.copy(text = e) } }
            stickerFor = null
        }
        Unit
    }
    if (showLayers) ModalBottomSheet(onDismissRequest = { showLayers = false }) {
        LayersSheet(s.doc ?: d) { showLayers = false }
    }
    if (showPrint) ModalBottomSheet(onDismissRequest = { showPrint = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PrintPanel(d, drv, dx, dy, two,
                onDx = { dx = it; sp.edit().putFloat("dx", it).apply() }, onDy = { dy = it; sp.edit().putFloat("dy", it).apply() },
                onTest = {
                    if (!direct) {
                        msg = "Test disponible avec le pilote intégré (adresse IP et pilote requis)."
                    } else {
                        run("Test recto…") { send(withContext(Dispatchers.Default) { StudioPrint.duplexTest(ctx, false, dx, dy) }, 1).also { verso = 2 } }
                    }
                },
                onSavePdf = {
                    run("Création du PDF…") {
                        val file = withContext(Dispatchers.Default) { pdf(d.sides.indices.toList()) }
                        withContext(Dispatchers.IO) { Output.save(ctx, OutType.PDF, "Créations", file.nameWithoutExtension) { o -> file.inputStream().use { it.copyTo(o) } } }
                        "Enregistré : Téléchargements/Canon/Créations/${file.name}"
                    }
                },
                onShare = {
                    run("Création du PDF…") {
                        val file = withContext(Dispatchers.Default) { pdf(d.sides.indices.toList()) }
                        val u = androidx.core.content.FileProvider.getUriForFile(ctx, "be.canonhub.files", file)
                        withContext(Dispatchers.Main) {
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
                                .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Partager"))
                        }
                        "PDF partagé."
                    }
                },
                onJpeg = {
                    run("Export de l'image…") {
                        val dd = s.doc ?: d
                        val px = (max(dd.w, dd.h) / 25.4f * 300).toInt().coerceAtMost(5000)
                        val bytes = withContext(Dispatchers.Default) {
                            val b = StudioDraw.preview(ctx, dd, s.side, px)
                            try { Output.encode(b, OutType.JPEG, 95) } finally { b.recycle() }
                        }
                        val nm = (dd.name.ifBlank { "Creation" } + "-" + (s.side + 1)).replace(Regex("""[\\/:*?"<>|]"""), "_")
                        withContext(Dispatchers.IO) { Output.save(ctx, OutType.JPEG, "Créations", nm) { it.write(bytes) } }
                        "Image 300 ppp : Images/Canon/Créations/$nm.jpg"
                    }
                },
            )
            StatusMsg(msg, busy)
            BigButton(if (two && direct) "Imprimer le recto" else "Imprimer", Icons.Filled.Print, StudioBrand, busy = busy) { print() }
            Spacer(Modifier.size(16.dp))
        }
    }

    Column(m.fillMaxSize()) {
        // Barre du haut.
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { s.close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Modèles") }
            Text(d.name.ifBlank { f.label }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(enabled = s.canUndo, onClick = { s.undo() }) { Icon(Icons.AutoMirrored.Filled.Undo, "Annuler") }
            IconButton(enabled = s.canRedo, onClick = { s.redo() }) { Icon(Icons.AutoMirrored.Filled.Redo, "Rétablir") }
            IconButton(onClick = { s.end(); showLayers = true }) { Icon(Icons.Filled.Layers, "Calques") }
            IconButton(onClick = {
                run("Enregistrement…") { val n = withContext(Dispatchers.IO) { StudioProjects.save(ctx, s.doc ?: d) }; "Projet « $n » enregistré." }
            }) { Icon(Icons.Filled.Save, "Enregistrer le projet") }
            FilledTonalIconButton(onClick = { s.end(); showPrint = true }) { Icon(Icons.Filled.Print, "Imprimer") }
        }
        if (d.sides.size > 1) Box(Modifier.padding(horizontal = 16.dp)) {
            Segmented(d.sides.indices.toList(), s.side, { f.sideNames().getOrElse(it) { "Face ${it + 1}" } }) { s.end(); s.side = it; s.sel = null; s.crop = false }
        }
        // Zone de travail : prend toute la place restante.
        EditCanvas(Modifier.weight(1f), d, img, bitmaps,
            onEditText = { textEdit = it }, onSticker = { stickerFor = it })
        if (msg.isNotEmpty() || busy) Box(Modifier.padding(horizontal = 16.dp)) { StatusMsg(msg, busy) }

        // Panneau du bas : outils d'ajout ou propriétés de l'élément choisi.
        Surface(shadowElevation = 10.dp, tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) {
                val l = s.layer
                if (l != null) {
                    var ptab by remember(l.id) { mutableIntStateOf(0) }
                    val tabs = layerTabs(l.kind)
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(kindIcon(l), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(layerName(l), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (l.kind == LKind.Text) IconButton(onClick = { textEdit = l.id }) { Icon(Icons.Filled.Edit, "Modifier le texte") }
                        if (l.kind == LKind.Sticker) IconButton(onClick = { stickerFor = l.id }) { Icon(Icons.Filled.EmojiEmotions, "Changer le motif") }
                        if (l.kind == LKind.Photo) IconButton(onClick = { pick(Pick.Replace) }) { Icon(Icons.Filled.Image, "Remplacer la photo") }
                        IconButton(onClick = { s.duplicate() }) { Icon(Icons.Filled.ContentCopy, "Dupliquer") }
                        IconButton(onClick = { s.delete(); s.crop = false }) { Icon(Icons.Filled.Delete, "Supprimer") }
                        IconButton(onClick = { s.edit { it.copy(locked = !it.locked) } }) {
                            Icon(if (l.locked) Icons.Filled.Lock else Icons.Filled.LockOpen, if (l.locked) "Déverrouiller" else "Verrouiller")
                        }
                        IconButton(onClick = { panelOpen = !panelOpen }) {
                            Icon(if (panelOpen) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, if (panelOpen) "Réduire" else "Agrandir")
                        }
                        IconButton(onClick = { s.end(); s.sel = null; s.crop = false }) { Icon(Icons.Filled.Check, "Terminé") }
                    }
                    if (panelOpen) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            tabs.forEachIndexed { i, t ->
                                FilterChip(selected = ptab == i, onClick = { s.end(); ptab = i }, label = { Text(t) })
                            }
                        }
                        Column(Modifier.fillMaxWidth().heightIn(max = panelH).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LayerPanel(l, d, tabs.getOrElse(ptab) { tabs[0] }, onReplace = { pick(Pick.Replace) },
                                onText = { textEdit = l.id }, onSticker = { stickerFor = l.id })
                        }
                    }
                } else {
                    val empty = d.side(s.side).layers.count { it.isSlot }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        StudioTool(Icons.Filled.Photo, if (empty > 0) "Photos ($empty)" else "Photo") { pick(Pick.Add) }
                        StudioTool(Icons.Filled.TextFields, "Texte") { addText() }
                        StudioTool(Icons.Filled.Category, "Forme") { addShape(LShape.Round) }
                        StudioTool(Icons.Filled.EmojiEmotions, "Sticker") { stickerFor = NEW_STICKER }
                        StudioTool(Icons.Filled.QrCode2, "QR code") { addQr() }
                        StudioTool(Icons.Filled.Wallpaper, "Fond") { pageOpen = !pageOpen }
                        StudioTool(Icons.Filled.Layers, "Calques") { showLayers = true }
                    }
                    if (pageOpen) Column(Modifier.fillMaxWidth().heightIn(max = panelH).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PagePanel(d, onBg = { pick(Pick.Bg) }, onShape = { addShape(it) })
                    } else Hint(
                        if (empty > 0) "$empty case(s) photo vide(s) : « Photos » les remplit dans l'ordre."
                        else "Touchez un élément pour le modifier. Double-touchez un texte pour l'écrire.",
                        Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioTool(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

private const val NEW_STICKER = -1L

private fun kindIcon(l: SLayer): ImageVector = when (l.kind) {
    LKind.Photo -> Icons.Filled.Photo; LKind.Text -> Icons.Filled.TextFields; LKind.Shape -> Icons.Filled.Category
    LKind.Sticker -> Icons.Filled.EmojiEmotions; LKind.Qr -> Icons.Filled.QrCode2
}

private fun layerName(l: SLayer): String = when (l.kind) {
    LKind.Photo -> if (l.uri == null) "Case photo vide" else "Photo"
    LKind.Text -> l.text.lineSequence().firstOrNull().orEmpty().ifBlank { "Texte" }
    LKind.Shape -> l.shape.label
    LKind.Sticker -> "Sticker ${l.text}"
    LKind.Qr -> "QR code"
}

private fun layerTabs(k: LKind): List<String> = when (k) {
    LKind.Text -> listOf("Texte", "Style", "Couleur", "Effets", "Position")
    LKind.Photo -> listOf("Photo", "Cadre", "Position")
    LKind.Shape -> listOf("Forme", "Couleur", "Position")
    LKind.Sticker -> listOf("Motif", "Position")
    LKind.Qr -> listOf("QR code", "Position")
}

private fun SLayer.toLocal(x: Float, y: Float): Pair<Float, Float> {
    val a = -rot * PI.toFloat() / 180f
    val dx = x - cx; val dy = y - cy
    return (dx * cos(a) - dy * sin(a)) to (dx * sin(a) + dy * cos(a))
}

private fun SLayer.toPage(lx: Float, ly: Float): Pair<Float, Float> {
    val a = rot * PI.toFloat() / 180f
    return (cx + lx * cos(a) - ly * sin(a)) to (cy + lx * sin(a) + ly * cos(a))
}

/** Agrandit / réduit autour du centre (texte : taille de police comprise). */
private fun SLayer.scaled(f: Float, maxW: Float): SLayer {
    val nw = (w * f).coerceIn(3f, maxW)
    val ff = nw / w
    return when (kind) {
        LKind.Text -> { val ns = (size * ff).coerceIn(1f, 200f); copy(w = nw, size = ns, h = ns * 1.35f * (text.count { it == '\n' } + 1) + 1f) }
        else -> copy(w = nw, h = (h * ff).coerceAtLeast(0.2f))
    }
}

/** Zone de travail : rendu, sélection, déplacement, poignées (taille, rotation), pincement, magnétisme. */
@Composable
private fun EditCanvas(mod: Modifier, d: SDoc, img: StudioDraw.Img, bitmaps: Map<String, Bitmap>, onEditText: (Long) -> Unit, onSticker: (Long) -> Unit) {
    val s = StudioStore
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    var gx by remember { mutableStateOf<Float?>(null) }
    var gy by remember { mutableStateOf<Float?>(null) }
    val raw = remember { Raw() }
    BoxWithConstraints(mod.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        val ratio = d.w / d.h
        val cw = if (maxWidth / ratio <= maxHeight) maxWidth else maxHeight * ratio
        val ch = cw / ratio
        Canvas(
            Modifier.size(cw, ch)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant))
                // Poignées : passe initiale, prioritaire sur les autres gestes.
                .pointerInput(d.format) {
                    val hr = 24.dp.toPx(); val off = 26.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val dd = s.doc ?: return@awaitEachGesture
                        val k = size.width / dd.w
                        val px = down.position.x / k; val py = down.position.y / k
                        val l0 = s.layer
                        var mode = 0
                        if (l0 != null && !l0.locked && !s.crop) {
                            val (rx, ry) = l0.toPage(l0.w / 2 + 0.8f, l0.h / 2 + 0.8f)
                            val (tx, ty) = l0.toPage(0f, -l0.h / 2 - 0.8f - off / k)
                            mode = when {
                                hypot(rx * k - down.position.x, ry * k - down.position.y) < hr -> 1
                                hypot(tx * k - down.position.x, ty * k - down.position.y) < hr -> 2
                                else -> 0
                            }
                        }
                        raw.grab = if (mode != 0) (l0?.id ?: 0L)
                        else dd.side(s.side).layers.let { ls -> ls.firstOrNull { it.id == s.sel && it.hit(px, py, 1.5f) } ?: ls.lastOrNull { it.hit(px, py, 1.5f) } }?.id ?: 0L
                        if (mode == 0 || l0 == null) return@awaitEachGesture
                        down.consume()
                        val hw = l0.w / 2 + 0.8f; val hh = l0.h / 2 + 0.8f
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            e.changes.forEach { it.consume() }
                            if (!c.pressed) break
                            val x = c.position.x / k; val y = c.position.y / k
                            if (mode == 1) {
                                val (lx, ly) = l0.toLocal(x, y)
                                if (l0.kind == LKind.Shape || l0.kind == LKind.Photo) {
                                    val nw = (2 * abs(lx) - 1.6f).coerceIn(2f, dd.w * 3)
                                    val nh = (2 * abs(ly) - 1.6f).coerceIn(if (l0.shape == LShape.Line) 0.2f else 2f, dd.h * 3)
                                    s.editLive { it.copy(w = nw, h = nh) }
                                } else {
                                    val fct = ((lx * hw + ly * hh) / (hw * hw + hh * hh)).coerceIn(0.05f, 20f)
                                    s.editLive { l0.scaled(fct, dd.w * 3).copy(cx = it.cx, cy = it.cy, rot = it.rot) }
                                }
                            } else {
                                var ang = (atan2(y - l0.cy, x - l0.cx) * 180f / PI.toFloat()) + 90f
                                ang = ((ang + 540f) % 360f) - 180f
                                val snap = (ang / 45f).roundToInt() * 45f
                                if (abs(ang - snap) < 4f) ang = snap
                                s.editLive { it.copy(rot = ang) }
                            }
                        }
                        s.end()
                    }
                }
                .pointerInput(d.format) {
                    detectTapGestures(
                        onTap = { p ->
                            val dd = s.doc ?: return@detectTapGestures
                            val k = size.width / dd.w
                            val hit = dd.side(s.side).layers.lastOrNull { it.hit(p.x / k, p.y / k, 1.5f) }
                            if (hit?.id != s.sel) { s.crop = false }
                            s.end(); s.sel = hit?.id
                        },
                        onDoubleTap = { p ->
                            val dd = s.doc ?: return@detectTapGestures
                            val k = size.width / dd.w
                            val hit = dd.side(s.side).layers.lastOrNull { it.hit(p.x / k, p.y / k, 1.5f) }
                            s.sel = hit?.id
                            when {
                                hit == null -> Unit
                                hit.kind == LKind.Text -> onEditText(hit.id)
                                hit.kind == LKind.Sticker -> onSticker(hit.id)
                                hit.kind == LKind.Photo && hit.uri != null -> s.crop = !s.crop
                            }
                            Unit
                        },
                    )
                }
                .pointerInput(d.format) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val dd = s.doc
                        if (dd != null && !down.isConsumed && !s.crop && raw.grab != 0L && raw.grab != s.sel) { s.end(); s.sel = raw.grab }
                        raw.id = 0
                        do { val e = awaitPointerEvent() } while (e.changes.any { it.pressed })
                        s.end(); gx = null; gy = null
                    }
                }
                .pointerInput(d.format) {
                    detectTransformGestures { _, pan, zoom, rotation ->
                        val dd = s.doc ?: return@detectTransformGestures
                        val l = s.layer ?: return@detectTransformGestures
                        if (l.locked) return@detectTransformGestures
                        // Un doigt : seulement si le geste part de l'élément choisi.
                        if (!s.crop && raw.grab != l.id && zoom == 1f && rotation == 0f) return@detectTransformGestures
                        val k = size.width / dd.w
                        val px = pan.x / k; val py = pan.y / k
                        if (s.crop && l.kind == LKind.Photo) {
                            val b = l.uri?.let { bitmaps[it] } ?: return@detectTransformGestures
                            val a = -l.rot * Math.PI.toFloat() / 180f
                            val lx = px * cos(a) - py * sin(a); val ly = px * sin(a) + py * cos(a)
                            val z = (l.zoom * zoom).coerceIn(1f, 6f)
                            val sc = max(l.w / b.width, l.h / b.height) * z
                            val ex = b.width * sc - l.w; val ey = b.height * sc - l.h
                            s.editLive {
                                it.copy(zoom = z,
                                    fx = if (ex > 0.05f) (it.fx - lx / ex).coerceIn(0f, 1f) else it.fx,
                                    fy = if (ey > 0.05f) (it.fy - ly / ey).coerceIn(0f, 1f) else it.fy)
                            }
                            return@detectTransformGestures
                        }
                        if (raw.id != l.id) { raw.id = l.id; raw.cx = l.cx; raw.cy = l.cy; raw.rot = l.rot }
                        raw.cx += px; raw.cy += py; raw.rot += rotation
                        val z = zoom.coerceIn(0.5f, 2f)
                        var nw = (l.w * z).coerceIn(3f, dd.w * 3); var nh = (l.h * z).coerceIn(0.2f, dd.h * 3)
                        val ns = if (l.kind == LKind.Text) (l.size * nw / l.w).coerceIn(1f, 200f) else l.size
                        if (l.kind == LKind.Text) nh = ns * 1.35f * (l.text.count { it == '\n' } + 1) + 1f
                        if (l.kind == LKind.Qr || l.kind == LKind.Sticker) nh = nw
                        // Magnétisme : centre et bords de la page (calque droit), angles droits.
                        var cx = raw.cx; var cy = raw.cy
                        var sx: Float? = null; var sy: Float? = null
                        val t = 1.5f
                        val straight = abs(raw.rot - (raw.rot / 90f).roundToInt() * 90f) < 4f
                        val rot = if (straight) (raw.rot / 90f).roundToInt() * 90f else raw.rot
                        if (abs(cx - dd.w / 2) < t) { cx = dd.w / 2; sx = cx }
                        if (abs(cy - dd.h / 2) < t) { cy = dd.h / 2; sy = cy }
                        if (straight && rot % 180f == 0f) {
                            if (sx == null && abs(cx - nw / 2) < t) { cx = nw / 2; sx = 0f }
                            if (sx == null && abs(cx + nw / 2 - dd.w) < t) { cx = dd.w - nw / 2; sx = dd.w }
                            if (sy == null && abs(cy - nh / 2) < t) { cy = nh / 2; sy = 0f }
                            if (sy == null && abs(cy + nh / 2 - dd.h) < t) { cy = dd.h - nh / 2; sy = dd.h }
                        }
                        gx = sx; gy = sy
                        s.editLive { it.copy(cx = cx, cy = cy, w = nw, h = nh, rot = rot, size = ns) }
                    }
                },
        ) {
            val dd = s.doc ?: return@Canvas
            val k = size.width / dd.w
            val hr = 10.dp.toPx() / k; val off = 26.dp.toPx() / k
            drawIntoCanvas { cv ->
                val n = cv.nativeCanvas
                n.save(); n.scale(k, k); n.clipRect(0f, 0f, dd.w, dd.h)
                StudioDraw.side(n, dd, dd.side(s.side), img, 0f, edit = true)
                StudioDraw.guides(n, dd, k)
                s.layer?.let { l ->
                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE; strokeWidth = 2f / k
                        color = if (s.crop) 0xFFF79009.toInt() else primary
                        if (l.locked) pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f / k, 4f / k), 0f)
                    }
                    n.save(); n.translate(l.cx, l.cy); n.rotate(l.rot)
                    val r = android.graphics.RectF(l.rect).apply { inset(-0.8f, -0.8f) }
                    n.drawRect(r, p)
                    if (!l.locked && !s.crop) {
                        val fillP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
                        p.pathEffect = null
                        // Rotation : poignée au-dessus.
                        n.drawLine(0f, r.top, 0f, r.top - off, p)
                        n.drawCircle(0f, r.top - off, hr, fillP); n.drawCircle(0f, r.top - off, hr, p)
                        n.drawArc(android.graphics.RectF(-hr * 0.5f, r.top - off - hr * 0.5f, hr * 0.5f, r.top - off + hr * 0.5f), -60f, 280f, false, p)
                        // Taille : poignée en bas à droite.
                        n.drawCircle(r.right, r.bottom, hr, fillP); n.drawCircle(r.right, r.bottom, hr, p)
                        n.drawLine(r.right - hr * 0.45f, r.bottom - hr * 0.45f, r.right + hr * 0.45f, r.bottom + hr * 0.45f, p)
                    }
                    n.restore()
                }
                val g = android.graphics.Paint().apply { color = 0xFFFF2E88.toInt(); strokeWidth = 1.5f / k }
                gx?.let { n.drawLine(it, 0f, it, dd.h, g) }
                gy?.let { n.drawLine(0f, it, dd.w, it, g) }
                n.restore()
            }
        }
    }
    if (s.crop) Hint("Recadrage : glissez la photo, pincez pour zoomer. Double-touchez pour terminer.", Modifier.padding(horizontal = 16.dp))
}

// ---------- Panneaux ----------

/** Couleurs proposées : thème, accents, fonds, noir et blanc, transparent éventuel. */
@Composable
private fun ColorRow(sel: Long, pal: Int, none: Boolean = false, onPick: (Long) -> Unit) {
    val p = CAL_PALS[pal.coerceIn(0, CAL_PALS.lastIndex)]
    val l = { c: Int -> c.toLong() and 0xFFFFFFFFL }
    val cols = (listOfNotNull(if (none) 0L else null, 0xFFFFFFFF, 0xFF000000, l(p.ink), l(p.accent), l(p.bg)) + CAL_ACCENTS + CAL_BGS).distinct()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        cols.forEach { c ->
            val on = c == sel
            Box(
                Modifier.size(30.dp).clip(CircleShape)
                    .background(if (c == 0L) Color.Transparent else Color(c.toInt()))
                    .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable { onPick(c) },
                contentAlignment = Alignment.Center,
            ) { if (c == 0L) Text("∅", style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun SliderRow(label: String, v: Float, range: ClosedFloatingPointRange<Float>, fmt: (Float) -> String, onChange: (Float) -> Unit) {
    Column {
        Text("$label : ${fmt(v)}", style = MaterialTheme.typography.labelLarge)
        Slider(value = v.coerceIn(range), onValueChange = onChange, valueRange = range, onValueChangeFinished = { StudioStore.end() })
    }
}

@Composable
private fun LayerPanel(l: SLayer, d: SDoc, tab: String, onReplace: () -> Unit, onText: () -> Unit, onSticker: () -> Unit) {
    val s = StudioStore
    val mm = { v: Float -> "%.1f mm".format(v) }
    when (tab) {
        "Position" -> PositionPanel(l, d)
        // ---- Texte ----
        "Texte" -> {
            Surface(onClick = onText, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l.text.ifBlank { "(vide)" }, Modifier.weight(1f), maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Filled.Edit, "Modifier", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Hint("Touchez le texte (ou double-touchez-le sur la création) pour l'écrire.")
            SliderRow("Taille", l.size, 1f..max(40f, min(d.w, d.h) * 0.4f), mm) { v ->
                s.editLive { it.copy(size = v, w = max(it.w, 5f), h = v * 1.35f * (it.text.count { c -> c == '\n' } + 1) + 1f) }
            }
            Segmented(listOf(0, 1, 2), l.align, { listOf("Gauche", "Centre", "Droite")[it] }) { a -> s.edit { it.copy(align = a) } }
        }
        "Style" -> {
            Label("Police")
            Chips(CalFont.entries, l.font, { it.label }) { fnt -> s.edit { it.copy(font = fnt) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(l.bold, { s.edit { it.copy(bold = !it.bold) } }, { Text("Gras", fontWeight = FontWeight.Bold) })
                FilterChip(l.italic, { s.edit { it.copy(italic = !it.italic) } }, { Text("Italique") })
                FilterChip(l.shadow, { s.edit { it.copy(shadow = !it.shadow) } }, { Text("Ombre") })
            }
            SliderRow("Largeur du bloc", l.w, 5f..d.w * 1.5f, mm) { v -> s.editLive { it.copy(w = v) } }
            SliderRow("Espacement", l.spacing, 0f..0.6f, { "%.2f".format(it) }) { v -> s.editLive { it.copy(spacing = v) } }
        }
        "Couleur" -> if (l.kind == LKind.Text) {
            Label("Couleur du texte")
            ColorRow(l.color, d.pal) { c -> s.edit { it.copy(color = c, role = Role.NONE) } }
            SliderRow("Contour", l.outline, 0f..1.5f, mm) { v -> s.editLive { it.copy(outline = v) } }
            if (l.outline > 0f) ColorRow(l.outlineColor, d.pal) { c -> s.edit { it.copy(outlineColor = c) } }
        } else {
            Label(if (l.shape == LShape.Frame) "Couleur du cadre" else "Remplissage")
            ColorRow(l.fill, d.pal, none = l.shape != LShape.Frame) { c -> s.edit { it.copy(fill = c, role = Role.NONE) } }
            SliderRow(if (l.shape == LShape.Frame) "Épaisseur" else "Contour", l.strokeW, 0f..6f, mm) { v -> s.editLive { it.copy(strokeW = v) } }
            if (l.strokeW > 0f && l.shape != LShape.Frame) ColorRow(l.stroke, d.pal) { c -> s.edit { it.copy(stroke = c, strokeRole = Role.NONE) } }
            Toggle("Ombre", l.shadow) { b -> s.edit { it.copy(shadow = b) } }
        }
        "Effets" -> {
            SliderRow("Courbure", l.arc, -270f..270f, { if (abs(it) < 5) "droit" else "${it.roundToInt()}°" }) { v ->
                s.editLive { it.copy(arc = if (abs(v) < 5f) 0f else v) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Droit" to 0f, "Arc ⌒" to 120f, "Arc ⌣" to -120f, "Cercle" to 270f).forEach { (n, v) ->
                    FilterChip(abs(l.arc - v) < 1f, { s.edit { it.copy(arc = v) } }, { Text(n) })
                }
            }
            SliderRow("Opacité", l.alpha, 0.1f..1f, { "${(it * 100).roundToInt()} %" }) { v -> s.editLive { it.copy(alpha = v) } }
        }
        // ---- Photo ----
        "Photo" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onReplace, modifier = Modifier.weight(1f)) { Text(if (l.uri == null) "Choisir" else "Remplacer") }
                if (l.uri != null) OutlinedButton(onClick = { s.crop = !s.crop }, modifier = Modifier.weight(1f)) { Text(if (s.crop) "Fin recadrage" else "Recadrer") }
            }
            Label("Filtre")
            Chips(CalFilter.entries, l.filter, { it.label }) { flt -> s.edit { it.copy(filter = flt) } }
            SliderRow("Zoom", l.zoom, 1f..6f, { "×%.1f".format(it) }) { v -> s.editLive { it.copy(zoom = v) } }
        }
        "Cadre" -> {
            Toggle("Ovale / rond", l.oval) { b -> s.edit { it.copy(oval = b) } }
            if (!l.oval) SliderRow("Coins arrondis", l.corner, 0f..min(l.w, l.h) / 2, mm) { v -> s.editLive { it.copy(corner = v) } }
            SliderRow("Bordure", l.border, 0f..8f, mm) { v -> s.editLive { it.copy(border = v) } }
            if (l.border > 0f) ColorRow(l.borderColor, d.pal) { c -> s.edit { it.copy(borderColor = c, strokeRole = Role.NONE) } }
            Toggle("Ombre", l.shadow) { b -> s.edit { it.copy(shadow = b) } }
        }
        // ---- Forme ----
        "Forme" -> {
            ShapeGrid(l.shape) { sh -> s.edit { it.copy(shape = sh, h = if (sh == LShape.Line) min(it.h, 1f) else if (it.shape == LShape.Line) it.w else it.h) } }
            if (l.shape == LShape.Round) SliderRow("Arrondi", l.corner, 0f..min(l.w, l.h) / 2, mm) { v -> s.editLive { it.copy(corner = v) } }
            SliderRow("Largeur", l.w, 1f..d.w * 1.5f, mm) { v -> s.editLive { it.copy(w = v) } }
            SliderRow("Hauteur", l.h, 0.2f..d.h * 1.5f, mm) { v -> s.editLive { it.copy(h = v) } }
        }
        // ---- Sticker ----
        "Motif" -> {
            OutlinedButton(onClick = onSticker, modifier = Modifier.fillMaxWidth()) { Text("Tous les motifs…") }
            EmojiGrid(l.text) { e -> s.edit { it.copy(text = e) } }
        }
        "QR code" -> QrPanel(l, d)
    }
}

/** Position, taille, rotation, ordre : boutons précis en plus des gestes. */
@Composable
private fun PositionPanel(l: SLayer, d: SDoc) {
    val s = StudioStore
    @Composable
    fun Btn(icon: ImageVector, label: String, onClick: () -> Unit) =
        FilledTonalIconButton(onClick = onClick, enabled = !l.locked) { Icon(icon, label) }
    if (l.locked) Hint("Élément verrouillé : touchez le cadenas pour le modifier.")
    Label("Déplacer (1 mm)")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Gauche") { s.edit { it.copy(cx = it.cx - 1f) } }
        Btn(Icons.Filled.KeyboardArrowUp, "Haut") { s.edit { it.copy(cy = it.cy - 1f) } }
        Btn(Icons.Filled.KeyboardArrowDown, "Bas") { s.edit { it.copy(cy = it.cy + 1f) } }
        Btn(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Droite") { s.edit { it.copy(cx = it.cx + 1f) } }
        Spacer(Modifier.width(8.dp))
        Btn(Icons.Filled.ZoomOut, "Réduire") { s.edit { it.scaled(0.9f, d.w * 3) } }
        Btn(Icons.Filled.ZoomIn, "Agrandir") { s.edit { it.scaled(1.1f, d.w * 3) } }
    }
    Label("Aligner sur la page")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val hw = l.w / 2; val hh = l.h / 2
        listOf<Pair<String, (SLayer) -> SLayer>>(
            "Centrer" to { x: SLayer -> x.copy(cx = d.w / 2, cy = d.h / 2) },
            "Centre ↔" to { x: SLayer -> x.copy(cx = d.w / 2) },
            "Centre ↕" to { x: SLayer -> x.copy(cy = d.h / 2) },
            "Gauche" to { x: SLayer -> x.copy(cx = hw) },
            "Droite" to { x: SLayer -> x.copy(cx = d.w - hw) },
            "Haut" to { x: SLayer -> x.copy(cy = hh) },
            "Bas" to { x: SLayer -> x.copy(cy = d.h - hh) },
            "Pleine page" to { x: SLayer -> if (x.kind == LKind.Photo || x.kind == LKind.Shape) x.copy(cx = d.w / 2, cy = d.h / 2, w = d.w, h = d.h, rot = 0f) else x.copy(cx = d.w / 2, rot = 0f) },
        ).forEach { (n, f) -> AssistChip(onClick = { if (!l.locked) s.edit(f) }, label = { Text(n) }) }
    }
    Label("Rotation")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn(Icons.Filled.Rotate90DegreesCcw, "−90°") { s.edit { it.copy(rot = ((it.rot - 90f + 540f) % 360f) - 180f) } }
        Btn(Icons.Filled.Rotate90DegreesCw, "+90°") { s.edit { it.copy(rot = ((it.rot + 90f + 540f) % 360f) - 180f) } }
        TextButton(onClick = { s.edit { it.copy(rot = 0f) } }, enabled = !l.locked) { Text("Droit") }
    }
    SliderRow("Angle", ((l.rot % 360f) + 540f) % 360f - 180f, -180f..180f, { "${it.roundToInt()}°" }) { v ->
        if (!l.locked) s.editLive { it.copy(rot = if (abs(v) < 2f) 0f else v) }
    }
    SliderRow("Opacité", l.alpha, 0.1f..1f, { "${(it * 100).roundToInt()} %" }) { v -> s.editLive { it.copy(alpha = v) } }
    Label("Ordre")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AssistChip(onClick = { s.order(99) }, label = { Text("Tout devant") }, leadingIcon = { Icon(Icons.Filled.FlipToFront, null, Modifier.size(18.dp)) })
        AssistChip(onClick = { s.order(1) }, label = { Text("Avancer") })
        AssistChip(onClick = { s.order(-1) }, label = { Text("Reculer") })
        AssistChip(onClick = { s.order(-99) }, label = { Text("Tout derrière") }, leadingIcon = { Icon(Icons.Filled.FlipToBack, null, Modifier.size(18.dp)) })
    }
}

@Composable
private fun ShapeGrid(sel: LShape?, onPick: (LShape) -> Unit) {
    LShape.entries.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { sh ->
                FilterChip(sh == sel, { onPick(sh) }, { Text(sh.label, maxLines = 1) }, Modifier.weight(1f))
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private val EMOJI_GROUPS = listOf(
    "Amour" to listOf("❤️", "💕", "💖", "💘", "💝", "💌", "😍", "🥰", "😘", "💋", "🌹", "💍"),
    "Fête" to listOf("🎉", "🎊", "🥳", "🎂", "🍰", "🎁", "🎈", "🥂", "🍾", "🎆", "✨", "⭐"),
    "Saisons" to listOf("🎄", "🎅", "❄️", "☃️", "🐣", "🌷", "☀️", "🏖️", "🍂", "🎃", "🌙", "🌈"),
    "Nature" to listOf("🌸", "🌻", "🌼", "🍀", "🌿", "🌳", "🦋", "🐝", "🐞", "🌊", "⛰️", "🔥"),
    "Animaux" to listOf("🐶", "🐱", "🐾", "🐰", "🦊", "🐻", "🐼", "🦁", "🐴", "🐦", "🐠", "🦄"),
    "Famille" to listOf("👶", "🍼", "👪", "💒", "🎓", "🏠", "👋", "👍", "🙏", "😊", "😂", "😎"),
    "Loisirs" to listOf("📸", "✈️", "🚗", "🚲", "⚽", "🎵", "🎸", "📚", "☕", "🍷", "🍕", "🎮"),
    "Symboles" to listOf("✔️", "❌", "❗", "❓", "➡️", "⬅️", "⬆️", "⬇️", "♻️", "☮️", "☯️", "💯"),
)

@Composable
private fun EmojiGrid(sel: String, onPick: (String) -> Unit) {
    EMOJI_GROUPS.forEach { (name, list) ->
        Label(name)
        list.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { e ->
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (e == sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .clickable { onPick(e) }, contentAlignment = Alignment.Center) { Text(e, style = MaterialTheme.typography.headlineSmall) }
                }
            }
        }
    }
}

@Composable
private fun StickerDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choisir un sticker") },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { EmojiGrid("", onPick) } },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun TextDialog(init: String, onDone: (String?) -> Unit) {
    var v by remember { mutableStateOf(TextFieldValue(init, TextRange(0, init.length))) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { fr.requestFocus() } }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text("Texte") },
        text = {
            OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth().focusRequester(fr), minLines = 2, maxLines = 8,
                supportingText = { Text("Retour à la ligne : touche Entrée") })
        },
        confirmButton = { TextButton(onClick = { onDone(v.text) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Annuler") } },
    )
}

/** Liste des calques de la face : choisir, ordonner, verrouiller, supprimer. */
@Composable
private fun LayersSheet(d: SDoc, onClose: () -> Unit) {
    val s = StudioStore
    val sd = d.side(s.side)
    Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Calques", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Hint("Du premier plan (en haut) au fond. Touchez un calque pour le modifier.")
        if (sd.layers.isEmpty()) Hint("Aucun élément : ajoutez photo, texte, forme…")
        val n = sd.layers.size
        sd.layers.asReversed().forEachIndexed { i, l ->
            val on = l.id == s.sel
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { s.end(); s.sel = l.id; s.crop = false; onClose() }
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(kindIcon(l), null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(layerName(l), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(enabled = i > 0, onClick = { s.sel = l.id; s.order(1) }) { Icon(Icons.Filled.KeyboardArrowUp, "Monter") }
                IconButton(enabled = i < n - 1, onClick = { s.sel = l.id; s.order(-1) }) { Icon(Icons.Filled.KeyboardArrowDown, "Descendre") }
                IconButton(onClick = { s.sel = l.id; s.edit { it.copy(locked = !it.locked) } }) {
                    Icon(if (l.locked) Icons.Filled.Lock else Icons.Filled.LockOpen, if (l.locked) "Déverrouiller" else "Verrouiller")
                }
                IconButton(onClick = { s.sel = l.id; s.delete() }) { Icon(Icons.Filled.Delete, "Supprimer") }
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}

@Composable
private fun QrPanel(l: SLayer, d: SDoc) {
    val s = StudioStore
    var kind by remember(l.id) { mutableStateOf(0) }
    var a by remember(l.id) { mutableStateOf("") }
    var b by remember(l.id) { mutableStateOf("") }
    var c by remember(l.id) { mutableStateOf("") }
    fun esc(v: String) = v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")
    Segmented(listOf(0, 1, 2, 3), kind, { listOf("Lien", "Wi-Fi", "Contact", "Texte")[it] }) { kind = it; a = ""; b = ""; c = "" }
    when (kind) {
        0 -> OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Adresse (https://…)") }, singleLine = true)
        1 -> {
            OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Nom du réseau") }, singleLine = true)
            OutlinedTextField(b, { b = it }, Modifier.fillMaxWidth(), label = { Text("Mot de passe") }, singleLine = true)
        }
        2 -> {
            OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Prénom Nom") }, singleLine = true)
            OutlinedTextField(b, { b = it }, Modifier.fillMaxWidth(), label = { Text("Téléphone") }, singleLine = true)
            OutlinedTextField(c, { c = it }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true)
        }
        else -> OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Texte") }, minLines = 2)
    }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        val t = when (kind) {
            0 -> a.trim().let { if (it.isNotEmpty() && !it.contains("://")) "https://$it" else it }
            1 -> "WIFI:T:WPA;S:${esc(a)};P:${esc(b)};;"
            2 -> {
                val parts = a.trim().split(Regex("\\s+"), limit = 2)
                "BEGIN:VCARD\nVERSION:3.0\nN:${parts.getOrElse(1) { "" }};${parts.getOrElse(0) { "" }}\nFN:${a.trim()}\nTEL:${b.trim()}\nEMAIL:${c.trim()}\nEND:VCARD"
            }
            else -> a
        }
        if (t.isNotBlank()) s.edit { it.copy(text = t) }
    }) { Text("Créer le QR code") }
    Hint("Contenu : " + l.text.take(80).replace('\n', ' ') + if (StudioDraw.qr(l.text) == null) " (vide ou trop long)" else "")
    Label("Couleur")
    ColorRow(l.color, d.pal) { col -> s.edit { it.copy(color = col, role = Role.NONE) } }
    Hint("Gardez un QR code foncé, d'au moins 2 cm, pour une lecture fiable.")
}

@Composable
private fun PagePanel(d: SDoc, onBg: () -> Unit, onShape: (LShape) -> Unit) {
    val s = StudioStore
    val sd = d.side(s.side)
    Label("Thème")
    Chips(CAL_PALS.indices.toList(), d.pal, { CAL_PALS[it].name }) { p -> s.set(d.themed(p)) }
    Label("Couleur de fond")
    ColorRow(sd.bg, d.pal) { c -> s.editSide { it.copy(bg = c, bgRole = Role.NONE) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onBg, modifier = Modifier.weight(1f)) { Text(if (sd.bgUri == null) "Photo de fond" else "Changer la photo") }
        if (sd.bgUri != null) OutlinedButton(onClick = { s.editSide { it.copy(bgUri = null) } }, modifier = Modifier.weight(1f)) { Text("Retirer") }
    }
    if (sd.bgUri != null) Toggle("Fond flouté", sd.bgBlur) { b -> s.editSide { it.copy(bgBlur = b) } }
    Label("Ajouter une forme")
    ShapeGrid(null) { onShape(it) }
}

@Composable
private fun PrintPanel(
    d: SDoc, drv: DriverState, dx: Float, dy: Float, two: Boolean,
    onDx: (Float) -> Unit, onDy: (Float) -> Unit, onTest: () -> Unit,
    onSavePdf: () -> Unit, onShare: () -> Unit, onJpeg: () -> Unit,
) {
    val s = StudioStore
    val f = d.format
    val sc = StudioPrint.scaleOf(f)
    Section("Mise en feuille", Icons.Filled.Collections, sub = f.sub + if (sc < 0.995f) " · ${(sc * 100).roundToInt()} %" else " · taille réelle") {
        if (f.cells > 1) Segmented(listOf(true, false), s.fill, { if (it) "Remplir (${f.cells})" else "1 exemplaire" }) { s.fill = it }
        if (f.grid == null && !f.tiled) Toggle("Traits de coupe et fond perdu", s.marks) { s.marks = it }
        Counter("Feuilles", s.sheets, 1..30) { s.sheets = it }
        Hint(paperHint(f))
    }
    if (drv.choices.isNotEmpty()) Section("Pilote", Icons.Filled.Tune) {
        DriverPicker(drv, "MediaType", "Type de papier", Icons.Filled.Style)
        DriverPicker(drv, "Resolution", "Qualité", Icons.Filled.Tune)
        DriverPicker(drv, "InputSlot", "Alimentation", Icons.AutoMirrored.Filled.Input)
    }
    if (two) Section("Recto-verso", Icons.Filled.Bookmark, sub = "Retournement guidé, feuille par feuille") {
        Hint("Faites une fois le test : il imprime des croix au recto puis au verso. Ajustez le décalage si elles ne se superposent pas.")
        OutlinedButton(onClick = onTest, modifier = Modifier.fillMaxWidth()) { Text("Test d'alignement recto-verso") }
        SliderRow("Décalage horizontal du verso", dx, -5f..5f, { "%+.1f mm".format(it) }) { onDx((it * 2).roundToInt() / 2f) }
        SliderRow("Décalage vertical du verso", dy, -5f..5f, { "%+.1f mm".format(it) }) { onDy((it * 2).roundToInt() / 2f) }
    }
    Section("Exporter", Icons.Filled.Share) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSavePdf, modifier = Modifier.weight(1f)) { Text("PDF") }
            OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) { Text("Partager") }
            OutlinedButton(onClick = onJpeg, modifier = Modifier.weight(1f)) { Text("Image") }
        }
        Hint("PDF : feuilles A4 prêtes à imprimer (verso placé pour un retournement gauche ↔ droite). Image : face affichée, 300 ppp.")
    }
}

