package be.canonhub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as UiCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.size

/** Tuile « Profil couleur » : fait défiler le profil des fichiers imprimés. */
class ProfileTile : TileService() {
    override fun onStartListening() { super.onStartListening(); update() }

    override fun onClick() {
        super.onClick()
        val ids = listOf(ColorProfiles.AUTO) + ColorProfiles.list(this).map { it.id }
        val i = ids.indexOf(ColorProfiles.activeId(this))
        ColorProfiles.setActive(this, ids[(i + 1) % ids.size])
        update()
    }

    private fun update() {
        val t = qsTile ?: return
        val id = ColorProfiles.activeId(this)
        val name = if (id == ColorProfiles.AUTO) "Auto" else ColorProfiles.active(this).name
        t.label = "Profil : $name"
        t.subtitle = "Impression de fichiers"
        t.state = if (id == ColorProfiles.INIT) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        t.updateTile()
    }
}

/** Choix du profil couleur + création, modification, export/import, aperçu du document. */
@Composable
fun ColorProfilePicker(
    thumb: Bitmap?, use: String = ColorProfiles.FILE,
    doc: Uri? = null, mime: String? = null, media: String? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf(ColorProfiles.list(ctx)) }
    var act by remember { mutableStateOf(ColorProfiles.activeId(ctx, use)) }
    var edit by remember { mutableStateOf<ColorProfile?>(null) }
    var info by remember { mutableStateOf("") }
    var showDoc by remember { mutableStateOf(false) }
    fun reload() { all = ColorProfiles.list(ctx); act = ColorProfiles.activeId(ctx, use) }
    val cur = all.firstOrNull { it.id == act } ?: ColorProfiles.initial
    val auto = act == ColorProfiles.AUTO

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) scope.launch {
            info = try {
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(u)?.use { it.write(ColorProfiles.export(ctx).toByteArray()) } }
                "Profils exportés."
            } catch (e: Exception) { "Export : ${e.message}" }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            info = try {
                val n = withContext(Dispatchers.IO) {
                    ColorProfiles.importJson(ctx, ctx.contentResolver.openInputStream(u)?.use { String(it.readBytes()) } ?: throw IOException("fichier illisible"))
                }
                reload(); "$n profil${if (n > 1) "s" else ""} importé${if (n > 1) "s" else ""}."
            } catch (e: Exception) { "Import : ${e.message}" }
        }
    }

    Text("Profil couleur", style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = auto, onClick = { ColorProfiles.setActive(ctx, ColorProfiles.AUTO, use); act = ColorProfiles.AUTO }, label = { Text("Auto") })
        all.forEach { p ->
            FilterChip(selected = p.id == act, onClick = { ColorProfiles.setActive(ctx, p.id, use); act = p.id }, label = { Text(p.name) })
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            val base = if (auto) ColorProfiles.initial else cur
            edit = base.copy(id = ColorProfiles.newId(), name = if (base.isInitial) "Mon profil" else base.name + " (copie)")
        }) { Text("Nouveau") }
        OutlinedButton(enabled = !auto && !cur.isInitial, onClick = { edit = cur }) { Text("Modifier") }
        if (doc != null && mime != null) OutlinedButton(onClick = { showDoc = true }) { Text("Aperçu") }
        TextButton(enabled = all.size > 1, onClick = { exporter.launch("profils-couleur.json") }) { Text("Exporter") }
        TextButton(onClick = { importer.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("Importer") }
    }
    Hint(
        when {
            auto -> "Auto : profil associé au papier, sinon au contenu détecté (texte, graphique, photo), sinon Initial."
            cur.isInitial -> "Initial : réglages d'origine (étalonnage + réglage du pilote)."
            else -> "Appliqué en plus du réglage du pilote. Profils communs à toute l'appli, choix mémorisé ici."
        },
    )
    if (info.isNotEmpty()) Hint(info)

    edit?.let { p ->
        ColorProfileEditor(p, thumb, isNew = all.none { it.id == p.id },
            onSave = { n, papers, contents ->
                ColorProfiles.save(ctx, n); ColorProfiles.setMappings(ctx, n.id, papers, contents)
                if (!auto) ColorProfiles.setActive(ctx, n.id, use)
                edit = null; reload()
            },
            onDelete = { ColorProfiles.delete(ctx, p.id); edit = null; reload() },
            onCancel = { edit = null },
        )
    }
    if (showDoc && doc != null && mime != null) DocPreview(doc, mime, use, media) { showDoc = false }
}

@Composable
private fun ColorProfileEditor(
    start: ColorProfile, thumb: Bitmap?, isNew: Boolean,
    onSave: (ColorProfile, Set<String>, Set<ColorProfiles.Content>) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var p by remember { mutableStateOf(start) }
    val undo = remember { mutableStateListOf(start) }
    val prevSaved = remember { if (isNew) null else ColorProfiles.previous(ctx, start.id) }
    var modes by remember { mutableStateOf<List<Gutenprint.Choice>>(emptyList()) }
    var papers by remember { mutableStateOf<List<Gutenprint.Choice>>(emptyList()) }
    var selPapers by remember { mutableStateOf(ColorProfiles.papersOf(ctx, start.id)) }
    var selContents by remember { mutableStateOf(ColorProfiles.contentsOf(ctx, start.id)) }
    var prev by remember { mutableStateOf<Bitmap?>(null) }
    var askDel by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    KeepAwake(busy)
    var msg by remember { mutableStateOf("") }
    var variants by remember { mutableStateOf(false) }
    var refNotes by remember { mutableStateOf<Pair<ColorProfile, List<String>>?>(null) }
    var curveCh by remember { mutableIntStateOf(0) }
    val small = remember(thumb) { thumb?.let { b -> val k = 320f / maxOf(b.width, b.height); if (k < 1) Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b } }

    LaunchedEffect(Unit) {
        if (Gutenprint.available) runCatching {
            val sel = PrinterPrefs(ctx).gpSel
            modes = runCatching { Gutenprint.choices(ctx, "ColorCorrection", sel) }.getOrDefault(emptyList())
            papers = runCatching { Gutenprint.choices(ctx, "MediaType", sel) }.getOrDefault(emptyList())
        }
    }
    LaunchedEffect(p, small) {
        val s = small ?: return@LaunchedEffect
        delay(120)
        prev = withContext(Dispatchers.Default) { ColorProfiles.preview(s, p) }
    }
    // Historique : un état mémorisé après une pause de réglage.
    LaunchedEffect(p) {
        delay(700)
        if (undo.lastOrNull() != p) { undo.add(p); if (undo.size > 40) undo.removeAt(0) }
    }

    fun job(start: String, block: suspend () -> String) {
        busy = true; msg = start
        scope.launch { msg = try { block() } catch (e: Exception) { "Échec : ${e.message}" }; busy = false }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) job("Préparation de la planche…") {
            val b = withContext(Dispatchers.Default) {
                val raw = ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: throw IOException("photo illisible")
                ColorProfiles.variantSheet(Images.decode(raw, 1600) ?: throw IOException("photo illisible"), p)
            }
            ColorProfiles.printSheet(ctx, b, p.driverOnly()) { msg = it }
            variants = true
            "Planche imprimée. Touchez le numéro de la meilleure vignette."
        }
    }
    val refPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) job("Numérisation du tirage…") {
            val ip = PrinterPrefs(ctx).ip
            if (ip.isBlank()) throw IOException("adresse IP manquante")
            val jpg = ScanService.keep(ctx) { Escl.scan(ip, 300, true, Area.A4) }
            msg = "Comparaison…"
            refNotes = withContext(Dispatchers.Default) {
                val raw = ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: throw IOException("original illisible")
                val o = Images.decode(raw, 1500) ?: throw IOException("original illisible")
                val s = Images.decode(jpg, 1500) ?: throw IOException("scan illisible")
                ColorProfiles.fromReference(p, o, s)
            }
            "Analyse terminée."
        }
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (isNew) "Nouveau profil couleur" else "Modifier le profil", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(p.name, { p = p.copy(name = it.take(30)) }, Modifier.fillMaxWidth(), label = { Text("Nom") }, singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = undo.size > 1, onClick = { undo.removeAt(undo.lastIndex); p = undo.last() }) { Text("Annuler (${undo.size - 1})") }
                    if (prevSaved != null) OutlinedButton(onClick = { p = prevSaved.copy(id = p.id) }) { Text("Version précédente") }
                    TextButton(onClick = { p = ColorProfile(p.id, p.name) }) { Text("Neutre") }
                }

                if (small != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(small.asImageBitmap(), "Original", Modifier.weight(1f).heightIn(max = 180.dp), contentScale = ContentScale.Fit)
                        Image((prev ?: small).asImageBitmap(), "Aperçu", Modifier.weight(1f).heightIn(max = 180.dp), contentScale = ContentScale.Fit)
                    }
                    Hint("Gauche : original. Droite : aperçu approximatif du profil.")
                }

                Section("Tons", sub = "1,00 / 0,00 = neutre") {
                    Knob("Luminosité", p.brightness, 0f..2f) { p = p.copy(brightness = it) }
                    Knob("Contraste", p.contrast, 0f..2f) { p = p.copy(contrast = it) }
                    Knob("Gamma", p.gamma, 0.5f..2f) { p = p.copy(gamma = it) }
                    Knob("Densité d'encre", p.density, 0.5f..1.5f) { p = p.copy(density = it) }
                    Knob("Ombres (− sombres, + claires)", p.shadows, -1f..1f) { p = p.copy(shadows = it) }
                    Knob("Hautes lumières", p.highlights, -1f..1f) { p = p.copy(highlights = it) }
                }
                Section("Couleurs", sub = "1,00 / 0,00 = neutre") {
                    Knob("Saturation (pilote)", p.saturation, 0f..2f) { p = p.copy(saturation = it) }
                    Knob("Vivacité", p.vivid, -1f..1f) { p = p.copy(vivid = it) }
                    Knob("Cyan", p.cyan, 0.5f..1.5f) { p = p.copy(cyan = it) }
                    Knob("Magenta", p.magenta, 0.5f..1.5f) { p = p.copy(magenta = it) }
                    Knob("Jaune", p.yellow, 0.5f..1.5f) { p = p.copy(yellow = it) }
                    Knob("Température (− froid, + chaud)", p.temp, -1f..1f) { p = p.copy(temp = it) }
                    Knob("Teinte (− vert, + magenta)", p.tint, -1f..1f) { p = p.copy(tint = it) }
                }
                Section("Courbes", sub = "Glissez les points verticalement", trailing = {
                    TextButton(enabled = p.curves[curveCh] != IDENT_CURVE, onClick = {
                        p = p.copy(curves = p.curves.toMutableList().also { it[curveCh] = IDENT_CURVE })
                    }) { Text("Réinitialiser") }
                }) {
                    OptChips("Canal", listOf(0, 1, 2, 3), curveCh, { listOf("Maître", "Rouge", "Vert", "Bleu")[it] }) { curveCh = it }
                    CurveEditor(p.curves[curveCh], listOf(Color.DarkGray, Color(0xFFD32F2F), Color(0xFF388E3C), Color(0xFF1976D2))[curveCh]) { n ->
                        p = p.copy(curves = p.curves.toMutableList().also { it[curveCh] = n })
                    }
                }
                Section("Base") {
                    Switcher("Appliquer l'étalonnage", p.calib, "Correction mesurée par l'assistant, avant le profil. Copie : toujours sa propre correction.") { p = p.copy(calib = it) }
                    if (modes.isNotEmpty()) OptChips("Mode couleur du pilote", listOf("") + modes.map { it.name }, p.mode,
                        { v -> if (v.isEmpty()) "Défaut" else modes.firstOrNull { it.name == v }?.text ?: v }) { p = p.copy(mode = it) }
                }
                Section("Choix automatique", sub = "Utilisé quand le profil « Auto » est choisi") {
                    if (papers.isNotEmpty()) {
                        Text("Papiers", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            papers.forEach { c ->
                                FilterChip(selected = c.name in selPapers, onClick = {
                                    selPapers = if (c.name in selPapers) selPapers - c.name else selPapers + c.name
                                }, label = { Text(c.text) })
                            }
                        }
                    }
                    Text("Contenu détecté", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColorProfiles.Content.entries.forEach { c ->
                            FilterChip(selected = c in selContents, onClick = {
                                selContents = if (c in selContents) selContents - c else selContents + c
                            }, label = { Text(c.label) })
                        }
                    }
                    Hint("Le papier passe avant le contenu. Une association reprise par ce profil quitte l'ancien.")
                }
                Section("Essais imprimés", sub = "A4, papier de l'écran Imprimer") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !busy, onClick = {
                            job("Mire…") { ColorProfiles.printSheet(ctx, ColorProfiles.chart(p.name), p) { msg = it }; "Mire imprimée avec « ${p.name} »." }
                        }) { Text("Mire avec ce profil") }
                        OutlinedButton(enabled = !busy, onClick = {
                            job("Mire…") { ColorProfiles.printSheet(ctx, ColorProfiles.chart("Initial"), ColorProfiles.initial) { msg = it }; "Mire Initial imprimée." }
                        }) { Text("Mire Initial") }
                    }
                    OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { photoPicker.launch(arrayOf("image/*")) }) {
                        Text("Planche de 9 variantes d'une photo")
                    }
                    if (variants) {
                        Text("Meilleure vignette :", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (0..8).forEach { k ->
                                OutlinedButton(onClick = { p = ColorProfiles.variant(p, k); variants = false; msg = "Variante ${k + 1} (${ColorProfiles.VARIANTS[k].label}) appliquée. Réimprimez pour affiner." }) { Text("${k + 1}") }
                            }
                        }
                    }
                    OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { refPicker.launch(arrayOf("image/*")) }) {
                        Text("Corriger d'après un tirage")
                    }
                    Hint("Imprimez une photo avec ce profil, posez le tirage sur la vitre, puis choisissez la photo d'origine : l'appli compare et propose.")
                    refNotes?.let { (n, notes) ->
                        notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { p = n; refNotes = null; msg = "Correction appliquée." }) { Text("Appliquer") }
                            OutlinedButton(onClick = { refNotes = null }) { Text("Ignorer") }
                        }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = p.name.isNotBlank() && !busy, onClick = { onSave(p.copy(name = p.name.trim()), selPapers, selContents) }) { Text("Enregistrer") }
                    OutlinedButton(onClick = onCancel) { Text("Fermer") }
                    if (!isNew) TextButton(onClick = { askDel = true }) { Text("Supprimer") }
                }
                if (askDel) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Supprimer « ${start.name} » ?", Modifier.weight(1f))
                    TextButton(onClick = onDelete) { Text("Oui") }
                    TextButton(onClick = { askDel = false }) { Text("Non") }
                }
            }
        }
    }
}

/** Éditeur de courbe : 5 points déplaçables verticalement. */
@Composable
private fun CurveEditor(pts: List<Int>, color: Color, onChange: (List<Int>) -> Unit) {
    val cur by rememberUpdatedState(pts)
    val cb by rememberUpdatedState(onChange)
    var idx by remember { mutableIntStateOf(-1) }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val lut = remember(pts) { ColorProfiles.curveLut(pts) }
    UiCanvas(
        Modifier.fillMaxWidth().aspectRatio(1f).pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { o -> idx = (o.x / size.width * 4).roundToInt().coerceIn(0, 4) },
                onDragEnd = { idx = -1 }, onDragCancel = { idx = -1 },
            ) { ch, _ ->
                ch.consume()
                if (idx >= 0) {
                    val y = (255 * (1 - ch.position.y / size.height)).roundToInt().coerceIn(0, 255)
                    cb(cur.toMutableList().also { it[idx] = y })
                }
            }
        },
    ) {
        val w = size.width; val h = size.height
        for (k in 0..4) {
            drawLine(grid, Offset(w * k / 4, 0f), Offset(w * k / 4, h))
            drawLine(grid, Offset(0f, h * k / 4), Offset(w, h * k / 4))
        }
        drawLine(grid, Offset(0f, h), Offset(w, 0f))
        val path = Path()
        for (v in 0..255) {
            val x = w * v / 255; val y = h * (1 - lut[v] / 255f)
            if (v == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 5f))
        pts.forEachIndexed { k, v -> drawCircle(color, if (k == idx) 22f else 14f, Offset(w * XS[k] / 255, h * (1 - v / 255f))) }
    }
}

/** Aperçu du document entier avec le profil effectif, page par page. */
@Composable
private fun DocPreview(uri: Uri, mime: String, use: String, media: String?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var page by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(1) }
    var compare by remember { mutableStateOf(false) }
    var prof by remember { mutableStateOf<ColorProfile?>(null) }
    var img by remember { mutableStateOf<Pair<Bitmap, Bitmap>?>(null) }

    LaunchedEffect(uri) {
        withContext(Dispatchers.IO) {
            count = runCatching { ColorProfiles.pageCount(ctx, uri, mime) }.getOrDefault(1)
            prof = ColorProfiles.resolve(ctx, use, media) { ColorProfiles.renderPage(ctx, uri, mime, 0, 300)?.let { ColorProfiles.classify(it) } }
        }
    }
    LaunchedEffect(page, prof) {
        val p = prof ?: return@LaunchedEffect
        img = null
        img = withContext(Dispatchers.Default) {
            ColorProfiles.renderPage(ctx, uri, mime, page, 1000)?.let { it to ColorProfiles.preview(it, p, calib = true) }
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Aperçu couleur", style = MaterialTheme.typography.titleLarge)
                Hint("Profil : ${prof?.name ?: "…"} · page ${page + 1}/$count · rendu approximatif (étalonnage inclus)")
                val pair = img
                if (pair == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (compare) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Image(pair.first.asImageBitmap(), "Original", Modifier.weight(1f), contentScale = ContentScale.Fit)
                    Image(pair.second.asImageBitmap(), "Profil", Modifier.weight(1f), contentScale = ContentScale.Fit)
                } else Image(pair.second.asImageBitmap(), "Aperçu", Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = page > 0, onClick = { page-- }) { Text("‹") }
                    OutlinedButton(enabled = page < count - 1, onClick = { page++ }) { Text("›") }
                    FilterChip(selected = compare, onClick = { compare = !compare }, label = { Text("Comparer") })
                    TextButton(onClick = onClose) { Text("Fermer") }
                }
            }
        }
    }
}
