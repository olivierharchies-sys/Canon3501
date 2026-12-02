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
internal fun StudioEditor(m: Modifier, d: SDoc, prefs: PrinterPrefs, ip: String, onPrint: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = keepScope("Studio")
    val s = StudioStore
    var busy by keep("Studio.busy") { mutableStateOf(false) }
    var msg by keep("Studio.msg") { mutableStateOf("") }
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

internal fun kindIcon(l: SLayer): ImageVector = when (l.kind) {
    LKind.Photo -> Icons.Filled.Photo; LKind.Text -> Icons.Filled.TextFields; LKind.Shape -> Icons.Filled.Category
    LKind.Sticker -> Icons.Filled.EmojiEmotions; LKind.Qr -> Icons.Filled.QrCode2
}

internal fun layerName(l: SLayer): String = when (l.kind) {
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
internal fun SLayer.scaled(f: Float, maxW: Float): SLayer {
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
